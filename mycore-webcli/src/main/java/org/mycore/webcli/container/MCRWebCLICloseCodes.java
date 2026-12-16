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

package org.mycore.webcli.container;

import jakarta.websocket.CloseReason;

/**
 * Application specific WebSocket close codes of the WebCLI (range 4000-4999 is reserved for applications).
 * The WebCLI client must not reconnect automatically after receiving one of these codes.
 */
public final class MCRWebCLICloseCodes {

    /**
     * Another WebSocket of the same MyCoRe session (e.g. a second browser tab) took over.
     */
    public static final CloseReason.CloseCode REPLACED = CloseReason.CloseCodes.getCloseCode(4000);

    /**
     * The MyCoRe session of the client is gone (timeout, logout or session steal attempt).
     * The client has to reload the page to log in again.
     */
    public static final CloseReason.CloseCode SESSION_INVALID = CloseReason.CloseCodes.getCloseCode(4001);

    private MCRWebCLICloseCodes() {
    }
}
