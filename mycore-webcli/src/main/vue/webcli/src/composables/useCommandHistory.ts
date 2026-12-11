import { ref } from 'vue';

import { loadCommandHistory, persistCommandHistory } from '@/services/settings';

export function useCommandHistory(commandHistorySize: () => number) {
  const entries = ref(loadCommandHistory());
  const draftIndex = ref(0);
  // true while the input typed before browsing is parked as the last entry
  const hasDraft = ref(false);

  function addEntry(value: string): void {
    const trimmed = value.trim();
    if (!trimmed) {
      return;
    }
    const nextEntries = [...entries.value];
    if (nextEntries.at(-1) !== trimmed) {
      nextEntries.push(trimmed);
    }
    while (nextEntries.length > commandHistorySize()) {
      nextEntries.shift();
    }
    entries.value = nextEntries;
    persistCommandHistory(entries.value);
  }

  function trimToSize(): void {
    const maxSize = commandHistorySize();
    if (entries.value.length > maxSize) {
      entries.value = entries.value.slice(-maxSize);
      persistCommandHistory(entries.value);
    }
  }

  function prepareBrowseDraft(currentCommand: string): void {
    if (draftIndex.value === 0 && currentCommand) {
      entries.value = [...entries.value, currentCommand];
      hasDraft.value = true;
      draftIndex.value += 1;
    }
  }

  function discardDraft(): void {
    if (hasDraft.value) {
      entries.value = entries.value.slice(0, -1);
    }
    hasDraft.value = false;
    draftIndex.value = 0;
  }

  function browseUp(currentCommand: string): string | null {
    prepareBrowseDraft(currentCommand);
    if (entries.value.length > draftIndex.value) {
      draftIndex.value += 1;
      return entries.value[entries.value.length - draftIndex.value] ?? currentCommand;
    }
    return null;
  }

  function browseDown(): string | null {
    if (draftIndex.value > 1) {
      draftIndex.value -= 1;
      return entries.value[entries.value.length - draftIndex.value] ?? null;
    }
    if (draftIndex.value === 1) {
      // without a draft, the input was empty before browsing
      const restoredInput = hasDraft.value ? null : '';
      discardDraft();
      return restoredInput;
    }
    return null;
  }

  function finalizeExecution(): void {
    discardDraft();
  }

  function clear(): void {
    entries.value = [];
    hasDraft.value = false;
    draftIndex.value = 0;
    window.localStorage.removeItem('commandHistory');
  }

  return {
    entries,
    addEntry,
    browseDown,
    browseUp,
    clear,
    finalizeExecution,
    trimToSize,
  };
}
