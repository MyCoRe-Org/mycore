export interface CommandEntry {
  command: string;
  help: string;
}

export interface CommandGroup {
  name: string;
  commands: CommandEntry[];
}

export interface SearchableCommand {
  command: string;
  groupName: string;
  help: string;
}

export interface LogEntry {
  exception: string | null;
  logLevel: string;
  message: string;
  time: number;
}

export interface Settings {
  historySize: number;
  comHistorySize: number;
  suggestionLimit: number;
  autoscroll: boolean;
  continueIfOneFails: boolean;
}

/**
 * - `connecting`: initial connection attempt
 * - `open`: connected to the server
 * - `unreachable`: the first connection attempt failed, a new attempt will be made automatically
 * - `reconnecting`: connection lost, a new connection will be established automatically
 * - `sessionExpired`: MyCoRe session is gone (timeout, logout, session steal attempt), page reload required
 * - `replaced`: another browser tab or window of the same session took over the connection
 */
export type ConnectionState =
  | 'connecting'
  | 'open'
  | 'unreachable'
  | 'reconnecting'
  | 'sessionExpired'
  | 'replaced';

export type TransportEvent =
  | { type: 'connection'; state: ConnectionState; reconnected?: boolean }
  | { type: 'commandList'; value: CommandGroup[] }
  | { type: 'log'; value: LogEntry }
  | { type: 'queue'; value: string[]; size: number }
  | { type: 'currentCommand'; value: string }
  | { type: 'continueIfOneFails'; value: boolean }
  | { type: 'noPermission' };
