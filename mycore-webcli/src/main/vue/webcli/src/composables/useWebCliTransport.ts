import { onBeforeUnmount, onMounted, ref } from 'vue';

import { buildPingUrl, WebCliTransport, type LocationLike } from '@/services/webcliTransport';
import type { CommandGroup, ConnectionState, LogEntry, TransportEvent } from '@/types';

export interface WebCliTransportClient {
  clearCommandList(): void;
  connect(): void;
  dispose(): void;
  getKnownCommands(): void;
  run(command: string): void;
  setContinueIfOneFails(value: boolean): void;
  startLog(): void;
  stopLog(): void;
  subscribe(listener: (event: TransportEvent) => void): () => void;
}

export interface UseWebCliTransportRuntime {
  cancelAnimationFrameFn?: (handle: number) => void;
  clearIntervalFn?: (handle: number) => void;
  createTransport?: () => WebCliTransportClient;
  fetchImpl?: (input: string, init?: RequestInit) => Promise<unknown>;
  locationLike?: LocationLike;
  requestAnimationFrameFn?: (callback: FrameRequestCallback) => number;
  setIntervalFn?: (handler: () => void, timeout: number) => number;
}

export interface BufferedLogEntry extends LogEntry {
  renderId: number;
}

export function useWebCliTransport(
  continueIfOneFails: () => boolean,
  logLimit: () => number,
  runtime: UseWebCliTransportRuntime = {}
) {
  const locationLike = runtime.locationLike ?? window.location;
  const fetchImpl = runtime.fetchImpl ?? ((input: string, init?: RequestInit) => window.fetch(input, init));
  const setIntervalFn = runtime.setIntervalFn ?? window.setInterval.bind(window);
  const clearIntervalFn = runtime.clearIntervalFn ?? window.clearInterval.bind(window);
  const requestAnimationFrameFn = runtime.requestAnimationFrameFn ?? window.requestAnimationFrame.bind(window);
  const cancelAnimationFrameFn = runtime.cancelAnimationFrameFn ?? window.cancelAnimationFrame.bind(window);
  const transport = runtime.createTransport?.() ?? new WebCliTransport(locationLike);
  const commandGroups = ref<CommandGroup[]>([]);
  const currentCommand = ref('');
  const queue = ref<string[]>([]);
  const queueLength = ref(0);
  const logs = ref<BufferedLogEntry[]>([]);
  const refreshRunning = ref(true);
  const permissionError = ref('');
  const lastLogAnnouncement = ref('');
  const liveStatus = ref('WebCLI ready.');
  const remoteContinueIfOneFails = ref<boolean | null>(null);
  const keepAliveHandle = ref<number | null>(null);
  const connectionState = ref<ConnectionState>('connecting');
  let hadPermission = false;
  let logFrameHandle: number | null = null;
  let nextLogRenderId = 1;
  let pendingLogs: BufferedLogEntry[] = [];
  let unsubscribeTransport: (() => void) | null = null;

  function resolveLogLimit(): number {
    const limit = logLimit();
    if (!Number.isFinite(limit)) {
      return 1;
    }
    return Math.max(1, Math.trunc(limit));
  }

  function trimLogs(): void {
    const maxEntries = resolveLogLimit();
    if (logs.value.length > maxEntries) {
      logs.value = logs.value.slice(-maxEntries);
    }
  }

  function flushLogs(): void {
    logFrameHandle = null;
    if (pendingLogs.length === 0) {
      return;
    }
    const latestLog = pendingLogs.at(-1);
    const nextLogs = [...logs.value, ...pendingLogs];
    pendingLogs = [];
    logs.value = nextLogs.slice(-resolveLogLimit());
    if (latestLog) {
      lastLogAnnouncement.value = `${latestLog.logLevel}: ${latestLog.message}`;
    }
  }

  function appendLog(entry: LogEntry): void {
    pendingLogs.push({
      ...entry,
      renderId: nextLogRenderId++,
    });
    const maxEntries = resolveLogLimit();
    if (pendingLogs.length > maxEntries) {
      pendingLogs = pendingLogs.slice(-maxEntries);
    }
    if (logFrameHandle === null) {
      logFrameHandle = requestAnimationFrameFn(flushLogs);
    }
  }

  function clearLogs(): void {
    if (logFrameHandle !== null) {
      cancelAnimationFrameFn(logFrameHandle);
      logFrameHandle = null;
    }
    pendingLogs = [];
    logs.value = [];
    lastLogAnnouncement.value = 'Logs cleared.';
  }

  function clearCommandQueue(): void {
    transport.clearCommandList();
  }

  function setRefresh(value: boolean): void {
    refreshRunning.value = value;
    if (value) {
      transport.startLog();
      liveStatus.value = 'Log refresh resumed.';
    } else {
      transport.stopLog();
      liveStatus.value = 'Log refresh paused.';
    }
  }

  function runCommand(command: string): void {
    transport.run(command);
    liveStatus.value = `Executed command ${command}.`;
  }

  function updateContinueIfOneFails(value: boolean): void {
    transport.setContinueIfOneFails(value);
  }

  function keepAlive(): void {
    const pingUrl = buildPingUrl(locationLike);
    fetchImpl(pingUrl, { credentials: 'same-origin' }).catch(() => undefined);
  }

  function onConnectionChange(state: ConnectionState, reconnected: boolean): void {
    const previousState = connectionState.value;
    connectionState.value = state;
    switch (state) {
      case 'open':
        if (reconnected) {
          // the server sends current command, queue and error policy on its own; the error policy may have been
          // changed by a running batch, so it must not be overwritten with the client value here.
          // The server restarts logging on every new connection, also after the silent reconnect at batch end.
          if (!refreshRunning.value) {
            transport.stopLog();
          }
        }
        // announce only the end of an outage the user was told about, not the silent reconnect at batch end
        if (previousState === 'reconnecting') {
          liveStatus.value = 'Connection to the server restored.';
        } else if (previousState === 'unreachable') {
          liveStatus.value = 'Connected to the server.';
        }
        break;
      case 'unreachable':
        liveStatus.value = 'Cannot connect to the server. Retrying...';
        break;
      case 'reconnecting':
        liveStatus.value = 'Connection to the server lost. Reconnecting...';
        break;
      case 'sessionExpired':
        liveStatus.value = 'Your session has expired. Reload the page to sign in again.';
        break;
      case 'replaced':
        liveStatus.value = 'The WebCLI was opened in another window.';
        break;
      default:
        break;
    }
  }

  onMounted(() => {
    unsubscribeTransport = transport.subscribe(event => {
      switch (event.type) {
        case 'connection':
          onConnectionChange(event.state, event.reconnected ?? false);
          break;
        case 'commandList':
          // only answered if the user is allowed to use the WebCLI
          hadPermission = true;
          commandGroups.value = event.value;
          break;
        case 'log':
          appendLog(event.value);
          break;
        case 'queue':
          queue.value = event.value;
          queueLength.value = event.size;
          break;
        case 'currentCommand':
          currentCommand.value = event.value;
          liveStatus.value = event.value ? `Currently running command ${event.value}.` : 'No command running currently.';
          break;
        case 'continueIfOneFails':
          remoteContinueIfOneFails.value = event.value;
          break;
        case 'noPermission':
          if (hadPermission) {
            // reconnected into a new (guest) session, e.g. after a session steal attempt
            onConnectionChange('sessionExpired', false);
            transport.dispose();
            break;
          }
          permissionError.value = "You don't have permission to use the MyCoRe WebCLI.";
          liveStatus.value = permissionError.value;
          break;
      }
    });
    transport.connect();
    transport.getKnownCommands();
    transport.startLog();
    transport.setContinueIfOneFails(continueIfOneFails());
    keepAliveHandle.value = setIntervalFn(keepAlive, 1740000);
  });

  onBeforeUnmount(() => {
    if (logFrameHandle !== null) {
      cancelAnimationFrameFn(logFrameHandle);
    }
    logFrameHandle = null;
    pendingLogs = [];
    if (unsubscribeTransport) {
      unsubscribeTransport();
    }
    transport.dispose();
    if (keepAliveHandle.value !== null) {
      clearIntervalFn(keepAliveHandle.value);
    }
  });

  return {
    clearCommandQueue,
    clearLogs,
    commandGroups,
    connectionState,
    currentCommand,
    lastLogAnnouncement,
    liveStatus,
    logs,
    permissionError,
    queue,
    queueLength,
    refreshRunning,
    remoteContinueIfOneFails,
    runCommand,
    setRefresh,
    trimLogs,
    updateContinueIfOneFails,
  };
}
