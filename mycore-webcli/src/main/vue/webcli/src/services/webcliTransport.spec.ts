import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  buildPingUrl,
  buildWebSocketUrl,
  CLOSE_REPLACED,
  CLOSE_SESSION_INVALID,
  getContextPath,
  WebCliTransport,
} from '@/services/webcliTransport';
import type { TransportEvent } from '@/types';

class FakeSocket {
  readyState = 1;

  sent: string[] = [];

  closed = false;

  onmessage: ((event: { data: string }) => void) | null = null;

  onopen: (() => void) | null = null;

  onclose: ((event: { code: number }) => void) | null = null;

  send(data: string): void {
    this.sent.push(data);
  }

  close(): void {
    this.closed = true;
    this.readyState = 3;
  }

  /** Simulates the server accepting the connection. */
  open(): void {
    this.readyState = 1;
    this.onopen?.();
  }

  /** Simulates a close reported by the browser, e.g. 1006 after a proxy dropped the TCP connection. */
  serverClose(code: number): void {
    this.readyState = 3;
    this.onclose?.({ code });
  }

  receive(message: Record<string, unknown>): void {
    this.onmessage?.({ data: JSON.stringify(message) });
  }
}

describe('webcli transport helpers', () => {
  it('derives the application context from the modules/webcli path', () => {
    expect(getContextPath('/myapp/modules/webcli/gui/index.html')).toBe('/myapp');
    expect(getContextPath('/modules/webcli/gui/index.html')).toBe('');
  });

  it('builds websocket and keepalive URLs from the current location', () => {
    const locationLike = {
      host: 'localhost:8080',
      pathname: '/myapp/modules/webcli/gui/index.html',
      protocol: 'https:',
    };

    expect(buildWebSocketUrl(locationLike)).toBe('wss://localhost:8080/myapp/ws/mycore-webcli/socket');
    expect(buildPingUrl(locationLike)).toBe('/myapp/echo/ping');
  });
});

describe('webcli transport protocol mapping', () => {
  it('sends protocol messages and routes incoming frames', () => {
    const socket = new FakeSocket();
    const seen: string[] = [];
    const transport = new WebCliTransport(
      {
        host: 'localhost',
        pathname: '/myapp/modules/webcli/gui/index.html',
        protocol: 'http:',
      },
      () => socket
    );

    transport.subscribe(event => {
      seen.push(event.type);
    });

    transport.connect();
    transport.getKnownCommands();
    transport.run('process resource demo.txt');

    expect(socket.sent).toEqual([
      JSON.stringify({ type: 'getKnownCommands' }),
      JSON.stringify({ type: 'run', command: 'process resource demo.txt' }),
    ]);

    socket.onmessage?.({
      data: JSON.stringify({
        type: 'commandQueue',
        return: ['cmd1'],
        size: 1,
      }),
    });
    socket.onmessage?.({ data: 'noPermission' });

    expect(seen).toEqual(['queue', 'noPermission']);
  });

  it('queues initial messages until the socket opens', () => {
    const socket = new FakeSocket();
    socket.readyState = 0;
    const transport = new WebCliTransport(
      {
        host: 'localhost',
        pathname: '/myapp/modules/webcli/gui/index.html',
        protocol: 'http:',
      },
      () => socket
    );

    transport.connect();
    transport.getKnownCommands();
    transport.startLog();

    expect(socket.sent).toEqual([]);

    socket.readyState = 1;
    socket.onopen?.();

    expect(socket.sent).toEqual([
      JSON.stringify({ type: 'getKnownCommands' }),
      JSON.stringify({ type: 'startLog' }),
    ]);
  });
});

describe('webcli transport connection lifecycle', () => {
  const location = {
    host: 'localhost',
    pathname: '/myapp/modules/webcli/gui/index.html',
    protocol: 'http:',
  };

  let sockets: FakeSocket[];
  let events: TransportEvent[];
  let transport: WebCliTransport;

  function connectionEvents(): TransportEvent[] {
    return events.filter(event => event.type === 'connection');
  }

  function latestSocket(): FakeSocket {
    const socket = sockets.at(-1);
    if (!socket) {
      throw new Error('no socket created');
    }
    return socket;
  }

  beforeEach(() => {
    vi.useFakeTimers();
    sockets = [];
    events = [];
    transport = new WebCliTransport(location, () => {
      const socket = new FakeSocket();
      socket.readyState = 0;
      sockets.push(socket);
      return socket;
    });
    transport.subscribe(event => events.push(event));
    transport.connect();
    latestSocket().open();
  });

  afterEach(() => {
    transport.dispose();
    vi.useRealTimers();
  });

  it('reports a lost connection and reconnects with increasing delays', () => {
    latestSocket().serverClose(1006);

    expect(connectionEvents().at(-1)).toEqual({ type: 'connection', state: 'reconnecting' });
    vi.advanceTimersByTime(999);
    expect(sockets).toHaveLength(1);
    vi.advanceTimersByTime(1);
    expect(sockets).toHaveLength(2);

    // server still unreachable: second attempt waits longer
    latestSocket().serverClose(1006);
    vi.advanceTimersByTime(1_999);
    expect(sockets).toHaveLength(2);
    vi.advanceTimersByTime(1);
    expect(sockets).toHaveLength(3);

    latestSocket().open();
    expect(connectionEvents().at(-1)).toEqual({ type: 'connection', state: 'open', reconnected: true });

    // backoff starts again after a successful connection
    latestSocket().serverClose(1006);
    vi.advanceTimersByTime(1_000);
    expect(sockets).toHaveLength(4);
  });

  it('reports a failed first connection as unreachable instead of lost', () => {
    const freshEvents: TransportEvent[] = [];
    const fresh = new WebCliTransport(location, () => {
      const socket = new FakeSocket();
      socket.readyState = 0;
      sockets.push(socket);
      return socket;
    });
    fresh.subscribe(event => freshEvents.push(event));
    fresh.connect();

    latestSocket().serverClose(1006);
    expect(freshEvents.at(-1)).toEqual({ type: 'connection', state: 'unreachable' });

    vi.advanceTimersByTime(1_000);
    latestSocket().open();
    expect(freshEvents.at(-1)).toEqual({ type: 'connection', state: 'open', reconnected: false });

    latestSocket().serverClose(1006);
    expect(freshEvents.at(-1)).toEqual({ type: 'connection', state: 'reconnecting' });
    fresh.dispose();
  });

  it('reconnects immediately and silently after a normal close by the server', () => {
    // MCRWebCLIContainer closes the connection with 1000 when a command batch is done
    latestSocket().serverClose(1000);

    expect(sockets).toHaveLength(2);
    expect(connectionEvents().map(event => event.type === 'connection' && event.state)).toEqual(['open']);

    latestSocket().open();
    expect(connectionEvents().at(-1)).toEqual({ type: 'connection', state: 'open', reconnected: true });
  });

  it('delivers messages sent while disconnected after reconnecting', () => {
    latestSocket().serverClose(1006);

    transport.run('process resource demo.txt');
    expect(sockets).toHaveLength(1);

    vi.advanceTimersByTime(1_000);
    latestSocket().open();

    expect(latestSocket().sent).toEqual([JSON.stringify({ type: 'run', command: 'process resource demo.txt' })]);
  });

  it.each([
    [CLOSE_SESSION_INVALID, 'sessionExpired'],
    [CLOSE_REPLACED, 'replaced'],
  ])('does not reconnect after application close code %i', (code, state) => {
    latestSocket().serverClose(code);
    transport.run('process resource demo.txt');
    vi.advanceTimersByTime(120_000);

    expect(sockets).toHaveLength(1);
    expect(connectionEvents().at(-1)).toEqual({ type: 'connection', state });
  });

  it('sends a ping only after the connection was idle', () => {
    const socket = latestSocket();

    vi.advanceTimersByTime(20_000);
    socket.receive({ type: 'log', return: { logLevel: 'INFO', message: 'busy', exception: null, time: 1 } });
    vi.advanceTimersByTime(20_000);
    expect(socket.sent).toEqual([]);

    vi.advanceTimersByTime(5_000);
    expect(socket.sent).toEqual([JSON.stringify({ type: 'ping' })]);

    socket.receive({ type: 'pong' });
    vi.advanceTimersByTime(10_000);
    expect(socket.closed).toBe(false);
    expect(sockets).toHaveLength(1);
  });

  it('gives up a connection that does not answer a ping and reconnects', () => {
    const halfOpen = latestSocket();

    vi.advanceTimersByTime(25_000);
    expect(halfOpen.sent).toEqual([JSON.stringify({ type: 'ping' })]);
    vi.advanceTimersByTime(10_000);

    expect(halfOpen.closed).toBe(true);
    expect(halfOpen.onclose).toBeNull();
    expect(connectionEvents().at(-1)).toEqual({ type: 'connection', state: 'reconnecting' });

    vi.advanceTimersByTime(1_000);
    expect(sockets).toHaveLength(2);
  });

  it('stops reconnecting when disposed', () => {
    latestSocket().serverClose(1006);
    transport.dispose();
    vi.advanceTimersByTime(120_000);

    expect(sockets).toHaveLength(1);
  });
});
