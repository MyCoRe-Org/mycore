/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.webcli.resources;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mycore.common.MCRSession;
import org.mycore.common.MCRSessionMgr;
import org.mycore.common.MCRSessionResolver;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.common.MCRTransactionManager;
import org.mycore.frontend.cli.annotation.MCRCommand;
import org.mycore.frontend.cli.annotation.MCRCommandGroup;
import org.mycore.frontend.servlets.MCRServlet;
import org.mycore.test.MyCoReTest;
import org.mycore.webcli.container.MCRWebCLICloseCodes;
import org.mycore.webcli.container.MCRWebCLIContainer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;

/**
 * Tests the connection lifecycle of the WebCLI WebSocket endpoint without a servlet container.
 * WebSocket sessions are mocked, MyCoRe sessions are real.
 */
@MyCoReTest
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.CLI.Classes.External.WebCLITest",
        classNameOf = MCRWebCLIResourceSocketsTest.TestCommands.class)
})
public class MCRWebCLIResourceSocketsTest {

    private static final long TIMEOUT_MILLIS = 10_000;

    private static final String SESSION_KEY = "MCRWebCLI";

    private MCRSession mcrSession;

    @BeforeEach
    void createMyCoReSession() {
        mcrSession = MCRSessionMgr.getCurrentSession();
        MCRSessionMgr.releaseCurrentSession();
    }

    @AfterEach
    void closeMyCoReSession() {
        if (mcrSession.getID() != null) {
            mcrSession.close();
        }
    }

    @Test
    void openWithoutMyCoReSessionIsClosedWithSessionInvalid() {
        TestSocket socket = new TestSocket("no-session", null);

        new MCRWebCLIResourceSockets().open(socket.session);

        assertEquals(List.of(MCRWebCLICloseCodes.SESSION_INVALID.getCode()), socket.closeCodes);
    }

    @Test
    void openWithClosedMyCoReSessionIsClosedWithSessionInvalid() {
        TestSocket socket = new TestSocket("closed-session", new MCRSessionResolver(mcrSession));
        mcrSession.close();

        new MCRWebCLIResourceSockets().open(socket.session);

        assertEquals(List.of(MCRWebCLICloseCodes.SESSION_INVALID.getCode()), socket.closeCodes);
    }

    @Test
    void messageAfterMyCoReSessionWasClosedIsClosedWithSessionInvalid() {
        TestSocket socket = new TestSocket("a", new MCRSessionResolver(mcrSession));
        MCRWebCLIResourceSockets endpoint = new MCRWebCLIResourceSockets();
        endpoint.open(socket.session);
        assertTrue(socket.closeCodes.isEmpty());

        // e.g. session timeout or session steal attempt detected by MCRServlet
        mcrSession.close();
        endpoint.message(socket.session, request("ping"));

        assertEquals(List.of(MCRWebCLICloseCodes.SESSION_INVALID.getCode()), socket.closeCodes);
    }

    @Test
    void pingIsAnsweredWithPong() {
        TestSocket socket = new TestSocket("a", new MCRSessionResolver(mcrSession));
        MCRWebCLIResourceSockets endpoint = new MCRWebCLIResourceSockets();
        endpoint.open(socket.session);

        endpoint.message(socket.session, request("ping"));

        assertTrue(socket.received(m -> "pong".equals(type(m))), () -> "No pong in " + socket.messages);
    }

    @Test
    void newSocketOfSameMyCoReSessionClosesPreviousSocketWithReplaced() {
        TestSocket first = new TestSocket("first", new MCRSessionResolver(mcrSession));
        TestSocket second = new TestSocket("second", new MCRSessionResolver(mcrSession));

        new MCRWebCLIResourceSockets().open(first.session);
        new MCRWebCLIResourceSockets().open(second.session);

        assertEquals(List.of(MCRWebCLICloseCodes.REPLACED.getCode()), first.closeCodes);
        assertTrue(second.closeCodes.isEmpty());
    }

    @Test
    void lateCloseOfReplacedSocketKeepsUpdatesForActiveSocket() {
        TestSocket first = new TestSocket("first", new MCRSessionResolver(mcrSession));
        TestSocket second = new TestSocket("second", new MCRSessionResolver(mcrSession));
        MCRWebCLIResourceSockets firstEndpoint = new MCRWebCLIResourceSockets();
        firstEndpoint.open(first.session);
        new MCRWebCLIResourceSockets().open(second.session);
        await(() -> second.received(m -> "commandQueue".equals(type(m))), "initial command queue");
        second.messages.clear();

        // Tomcat detects the broken TCP connection of the first socket only now (EOFException -> @OnClose)
        firstEndpoint.close(first.session);
        container().clearCommandList();

        await(() -> second.received(m -> "commandQueue".equals(type(m))), "command queue after late close");
    }

    @Test
    void reconnectReceivesErrorPolicyChangedWhileDisconnected() {
        TestSocket first = new TestSocket("first", new MCRSessionResolver(mcrSession));
        MCRWebCLIResourceSockets firstEndpoint = new MCRWebCLIResourceSockets();
        firstEndpoint.open(first.session);
        firstEndpoint.close(first.session);

        // "skip on error" executed by a running batch while no client is connected
        container().setContinueIfOneFails(true, true);
        TestSocket second = new TestSocket("second", new MCRSessionResolver(mcrSession));
        new MCRWebCLIResourceSockets().open(second.session);

        JsonObject policy = second.lastMessageOfType("continueIfOneFails");
        assertTrue(policy != null && policy.get("value").getAsBoolean(), () -> "Got " + second.messages);
    }

    /**
     * A blocking send that fails makes Tomcat call {@code @OnClose} on the sending thread, which still holds the
     * websocket lock. Meanwhile a new socket of the same MyCoRe session takes over. Both threads must not wait for
     * each other.
     */
    @Test
    void closeOnBlockedSendingThreadDoesNotDeadlockWithReconnect() throws InterruptedException {
        TestSocket first = new TestSocket("first", new MCRSessionResolver(mcrSession));
        MCRWebCLIResourceSockets firstEndpoint = new MCRWebCLIResourceSockets();
        firstEndpoint.open(first.session);
        CountDownLatch sendBlocked = new CountDownLatch(1);
        CountDownLatch releaseSend = new CountDownLatch(1);
        first.onSend = text -> {
            if (!text.contains("continueIfOneFails")) {
                return;
            }
            sendBlocked.countDown();
            awaitLatch(releaseSend);
            // like Tomcat's WsSession.doClose() after a failed or timed out blocking send
            first.open = false;
            firstEndpoint.close(first.session);
            throw new IOException("Send timed out");
        };
        ReentrantLock websocketLock = container().getWebsocketLock();

        Thread sender = startDaemon("sender", () -> container().setContinueIfOneFails(true, true));
        assertTrue(sendBlocked.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS), "Send did not start");
        TestSocket second = new TestSocket("second", new MCRSessionResolver(mcrSession));
        Thread reconnect = startDaemon("reconnect", () -> new MCRWebCLIResourceSockets().open(second.session));
        await(() -> websocketLock.hasQueuedThread(reconnect), "reconnect waiting for the websocket");
        releaseSend.countDown();

        sender.join(TIMEOUT_MILLIS);
        reconnect.join(TIMEOUT_MILLIS);
        assertFalse(sender.isAlive() || reconnect.isAlive(), "Deadlock between sending thread and reconnect");
        JsonObject policy = second.lastMessageOfType("continueIfOneFails");
        assertTrue(policy != null && policy.get("value").getAsBoolean(), () -> "Got " + second.messages);
    }

    /**
     * Command failures are handled by the regular error path. The current command was left over only if the
     * transaction cleanup after a command failed (e.g. lost database connection).
     */
    @Test
    void currentCommandIsResetWhenTransactionCleanupFails() {
        TestSocket socket = new TestSocket("a", new MCRSessionResolver(mcrSession));
        new MCRWebCLIResourceSockets().open(socket.session);
        // the client requests the known commands on start, which initializes them
        MCRWebCLIContainer.getKnownCommands();
        MCRTransactionManager.TransactionLoader defaultLoader = MCRTransactionManager.getTransactionLoader();
        MCRTransactionManager.setTransactionLoader(() -> {
            if (TestCommands.failTransactions) {
                throw new IllegalStateException("Database connection lost");
            }
            return defaultLoader.load();
        });
        try {
            container().addCommand(TestCommands.FAIL_TRANSACTIONS_SYNTAX);

            await(() -> socket.received(m -> "currentCommand".equals(type(m))
                && TestCommands.FAIL_TRANSACTIONS_SYNTAX.equals(m.get("return").getAsString())), "command start");
            await(() -> {
                JsonObject last = socket.lastMessageOfType("currentCommand");
                return last != null && last.get("return").getAsString().isEmpty();
            }, "reset of current command");
        } finally {
            MCRTransactionManager.setTransactionLoader(defaultLoader);
            TestCommands.failTransactions = false;
        }
    }

    @Test
    void closeAfterRejectedOpenDoesNotFail() {
        TestSocket socket = new TestSocket("a", null);
        MCRWebCLIResourceSockets endpoint = new MCRWebCLIResourceSockets();
        endpoint.open(socket.session);

        endpoint.close(socket.session);

        assertNull(mcrSession.get(SESSION_KEY));
        assertFalse(socket.session.isOpen());
    }

    private MCRWebCLIContainer container() {
        MCRWebCLIContainer container = (MCRWebCLIContainer) mcrSession.get(SESSION_KEY);
        if (container == null) {
            fail("No WebCLI container bound to MyCoRe session");
        }
        return container;
    }

    private static JsonObject request(String type) {
        JsonObject request = new JsonObject();
        request.addProperty("type", type);
        return request;
    }

    private static String type(JsonObject message) {
        return message.has("type") ? message.get("type").getAsString() : null;
    }

    private static Thread startDaemon(String name, Runnable task) {
        Thread thread = new Thread(task, "webcli-test-" + name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("Timeout waiting for latch");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void await(BooleanSupplier condition, String description) {
        long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                fail("Timeout waiting for " + description);
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted while waiting for " + description);
            }
        }
    }

    /**
     * Mocked WebSocket session that records sent messages and close codes.
     */
    private static final class TestSocket {

        final Session session = mock(Session.class);

        final List<JsonObject> messages = new CopyOnWriteArrayList<>();

        final List<Integer> closeCodes = new CopyOnWriteArrayList<>();

        volatile boolean open = true;

        /** Called before a message is recorded, may block or throw to simulate a broken connection. */
        volatile SendHook onSend = text -> {
        };

        TestSocket(String id, MCRSessionResolver resolver) {
            Map<String, Object> userProperties = new HashMap<>();
            if (resolver != null) {
                userProperties.put(MCRServlet.ATTR_MYCORE_SESSION, resolver);
            }
            RemoteEndpoint.Basic remote = mock(RemoteEndpoint.Basic.class);
            try {
                doAnswer(invocation -> {
                    String text = invocation.getArgument(0);
                    onSend.beforeSend(text);
                    if (text.startsWith("{")) {
                        messages.add(JsonParser.parseString(text).getAsJsonObject());
                    }
                    return null;
                }).when(remote).sendText(anyString());
                doAnswer(invocation -> {
                    CloseReason reason = invocation.getArgument(0);
                    closeCodes.add(reason.getCloseCode().getCode());
                    open = false;
                    return null;
                }).when(session).close(any(CloseReason.class));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            when(session.getId()).thenReturn(id);
            when(session.getUserProperties()).thenReturn(userProperties);
            when(session.getBasicRemote()).thenReturn(remote);
            when(session.isOpen()).thenAnswer(invocation -> open);
        }

        boolean received(Predicate<JsonObject> matcher) {
            return messages.stream().anyMatch(matcher);
        }

        JsonObject lastMessageOfType(String type) {
            return messages.reversed().stream()
                .filter(m -> type.equals(type(m)))
                .findFirst()
                .orElse(null);
        }
    }

    @FunctionalInterface
    private interface SendHook {
        void beforeSend(String text) throws IOException;
    }

    @MCRCommandGroup(name = "WebCLI test commands")
    public static class TestCommands {

        static final String FAIL_TRANSACTIONS_SYNTAX = "webcli test fail following transactions";

        static volatile boolean failTransactions;

        @MCRCommand(syntax = FAIL_TRANSACTIONS_SYNTAX, help = "Lets all following transactions fail")
        public static void failFollowingTransactions() {
            // the command succeeds, the transaction cleanup afterwards fails
            failTransactions = true;
        }
    }
}
