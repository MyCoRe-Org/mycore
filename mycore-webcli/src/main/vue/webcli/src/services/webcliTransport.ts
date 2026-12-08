import type { CommandGroup, LogEntry, TransportEvent } from '@/types';

export interface LocationLike {
  host: string;
  pathname: string;
  protocol: string;
}

export interface WebSocketLike {
  readyState: number;
  send(data: string): void;
  close(code?: number, reason?: string): void;
  onmessage: ((event: MessageEvent<string>) => void) | null;
  onopen: ((event: Event) => void) | null;
  onclose: ((event: CloseEvent) => void) | null;
}

const CLOSE_NORMAL = 1000;

/** Application close codes sent by MCRWebCLIResourceSockets, see MCRWebCLICloseCodes. */
export const CLOSE_REPLACED = 4000;
export const CLOSE_SESSION_INVALID = 4001;

export interface WebCliTransportOptions {
  /** Send a ping if no message was received for this time. */
  heartbeatIdleMs?: number;
  /** Treat the connection as dead if no message arrives this long after a ping. */
  heartbeatTimeoutMs?: number;
  /** Delays between reconnect attempts, the last one is used for all further attempts. */
  reconnectDelaysMs?: number[];
}

const DEFAULT_OPTIONS: Required<WebCliTransportOptions> = {
  heartbeatIdleMs: 25_000,
  heartbeatTimeoutMs: 10_000,
  reconnectDelaysMs: [1_000, 2_000, 4_000, 8_000, 16_000, 30_000],
};

export type WebSocketFactory = (url: string) => WebSocketLike;

export function getContextPath(pathname: string): string {
  const marker = '/modules/webcli/gui/';
  const index = pathname.indexOf(marker);
  if (index >= 0) {
    return pathname.slice(0, index);
  }
  return '';
}

export function buildWebSocketUrl(locationLike: LocationLike): string {
  const protocol = locationLike.protocol === 'https:' ? 'wss://' : 'ws://';
  const contextPath = getContextPath(locationLike.pathname);
  return `${protocol}${locationLike.host}${contextPath}/ws/mycore-webcli/socket`;
}

export function buildPingUrl(locationLike: LocationLike): string {
  return `${getContextPath(locationLike.pathname)}/echo/ping`;
}

export class WebCliTransport {
  private readonly listeners = new Set<(event: TransportEvent) => void>();

  private readonly factory: WebSocketFactory;

  private readonly locationLike: LocationLike;

  private readonly options: Required<WebCliTransportOptions>;

  private socket: WebSocketLike | null = null;

  private pendingMessages: string[] = [];

  private hasBeenOpen = false;

  private reconnectAttempt = 0;

  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;

  private idleTimer: ReturnType<typeof setTimeout> | null = null;

  private heartbeatTimeoutTimer: ReturnType<typeof setTimeout> | null = null;

  /** Set when reconnecting cannot help: session expired, replaced by another tab or disposed. */
  private terminated = false;

  constructor(
    locationLike: LocationLike = window.location,
    factory: WebSocketFactory = url => new WebSocket(url),
    options: WebCliTransportOptions = {}
  ) {
    this.locationLike = locationLike;
    this.factory = factory;
    this.options = { ...DEFAULT_OPTIONS, ...options };
  }

  subscribe(listener: (event: TransportEvent) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  connect(): void {
    if (this.terminated) {
      return;
    }
    this.clearReconnectTimer();
    const socket = this.factory(buildWebSocketUrl(this.locationLike));
    socket.onopen = () => this.handleOpen(socket);
    socket.onmessage = event => {
      if (socket === this.socket) {
        this.armHeartbeat();
        this.handleMessage(event.data);
      }
    };
    socket.onclose = event => this.handleClose(socket, event);
    this.socket = socket;
  }

  /** Stops all timers and closes the connection without reconnecting. */
  dispose(): void {
    this.terminated = true;
    this.pendingMessages = [];
    this.clearReconnectTimer();
    this.clearHeartbeat();
    const socket = this.socket;
    this.socket = null;
    if (socket) {
      this.abandon(socket);
    }
  }

  getKnownCommands(): void {
    this.send({ type: 'getKnownCommands' });
  }

  run(command: string): void {
    if (command.trim()) {
      this.send({ type: 'run', command });
    }
  }

  startLog(): void {
    this.send({ type: 'startLog' });
  }

  stopLog(): void {
    this.send({ type: 'stopLog' });
  }

  clearCommandList(): void {
    this.send({ type: 'clearCommandList' });
  }

  setContinueIfOneFails(value: boolean): void {
    this.send({ type: 'continueIfOneFails', value });
  }

  private send(message: Record<string, unknown>): void {
    if (this.terminated) {
      return;
    }
    const payload = JSON.stringify(message);
    if (this.socket?.readyState === 1) {
      this.socket.send(payload);
      return;
    }
    this.pendingMessages.push(payload);
    if (!this.socket && this.reconnectTimer === null) {
      this.connect();
    }
  }

  private handleOpen(socket: WebSocketLike): void {
    if (socket !== this.socket) {
      return;
    }
    const reconnected = this.hasBeenOpen;
    this.hasBeenOpen = true;
    this.reconnectAttempt = 0;
    this.armHeartbeat();
    this.emit({ type: 'connection', state: 'open', reconnected });
    this.flushPendingMessages();
  }

  private handleClose(socket: WebSocketLike, event: Pick<CloseEvent, 'code'>): void {
    if (socket !== this.socket) {
      // a socket we already gave up on, e.g. after a heartbeat timeout
      return;
    }
    this.socket = null;
    this.clearHeartbeat();
    switch (event.code) {
      case CLOSE_SESSION_INVALID:
        this.terminate('sessionExpired');
        break;
      case CLOSE_REPLACED:
        this.terminate('replaced');
        break;
      case CLOSE_NORMAL:
        if (this.reconnectAttempt === 0) {
          // the server closes the connection after a command batch is done: reconnect silently
          this.connect();
        } else {
          this.scheduleReconnect();
        }
        break;
      default:
        this.scheduleReconnect();
        break;
    }
  }

  private terminate(state: 'sessionExpired' | 'replaced'): void {
    this.terminated = true;
    this.pendingMessages = [];
    this.clearReconnectTimer();
    this.emit({ type: 'connection', state });
  }

  private scheduleReconnect(): void {
    const delays = this.options.reconnectDelaysMs;
    const delay = delays[Math.min(this.reconnectAttempt, delays.length - 1)] ?? 0;
    this.reconnectAttempt++;
    this.clearReconnectTimer();
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect();
    }, delay);
    // there was never a connection, e.g. the server is down on page load: nothing was lost yet
    this.emit({ type: 'connection', state: this.hasBeenOpen ? 'reconnecting' : 'unreachable' });
  }

  /** (Re)starts the idle timer; called whenever the connection proved to be alive. */
  private armHeartbeat(): void {
    this.clearHeartbeat();
    this.idleTimer = setTimeout(() => this.sendHeartbeat(), this.options.heartbeatIdleMs);
  }

  private sendHeartbeat(): void {
    this.idleTimer = null;
    const socket = this.socket;
    if (!socket || socket.readyState !== 1) {
      return;
    }
    socket.send(JSON.stringify({ type: 'ping' }));
    this.heartbeatTimeoutTimer = setTimeout(() => {
      this.heartbeatTimeoutTimer = null;
      if (socket !== this.socket) {
        return;
      }
      // the browser did not notice that the connection is dead (half-open TCP connection)
      this.socket = null;
      this.abandon(socket);
      this.scheduleReconnect();
    }, this.options.heartbeatTimeoutMs);
  }

  private clearHeartbeat(): void {
    if (this.idleTimer !== null) {
      clearTimeout(this.idleTimer);
      this.idleTimer = null;
    }
    if (this.heartbeatTimeoutTimer !== null) {
      clearTimeout(this.heartbeatTimeoutTimer);
      this.heartbeatTimeoutTimer = null;
    }
  }

  private clearReconnectTimer(): void {
    if (this.reconnectTimer !== null) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }

  private abandon(socket: WebSocketLike): void {
    socket.onopen = null;
    socket.onmessage = null;
    socket.onclose = null;
    try {
      socket.close();
    } catch {
      // socket is unusable anyway
    }
  }

  private flushPendingMessages(): void {
    if (!this.socket || this.socket.readyState !== 1 || this.pendingMessages.length === 0) {
      return;
    }
    const messages = [...this.pendingMessages];
    this.pendingMessages = [];
    messages.forEach(message => this.socket?.send(message));
  }

  private emit(event: TransportEvent): void {
    this.listeners.forEach(listener => listener(event));
  }

  private handleMessage(data: string): void {
    if (data === 'noPermission') {
      this.emit({ type: 'noPermission' });
      return;
    }
    const message = JSON.parse(data) as Record<string, unknown>;
    switch (message.type) {
      case 'log':
        this.emit({ type: 'log', value: message.return as LogEntry });
        break;
      case 'commandQueue':
        this.emit({
          type: 'queue',
          value: (message.return as string[]) ?? [],
          size: Number(message.size) || 0,
        });
        break;
      case 'currentCommand':
        this.emit({ type: 'currentCommand', value: String(message.return ?? '') });
        break;
      case 'getKnownCommands':
        this.emit({
          type: 'commandList',
          value: ((message.return as { commands?: CommandGroup[] })?.commands ?? []) as CommandGroup[],
        });
        break;
      case 'continueIfOneFails':
        if (typeof message.value === 'boolean') {
          this.emit({ type: 'continueIfOneFails', value: message.value });
        }
        break;
      default:
        break;
    }
  }
}
