<script setup lang="ts">
import { computed, ref } from 'vue';

import { useDialogLifecycle } from '@/composables/useDialogLifecycle';

export type SessionEndReason = 'sessionExpired' | 'replaced';

const props = defineProps<{
  reason: SessionEndReason | null;
}>();

const emit = defineEmits<{
  reload: [];
}>();

const dialogRef = ref<HTMLDialogElement | null>(null);
const reloadButtonRef = ref<HTMLButtonElement | null>(null);
const isOpen = computed(() => props.reason !== null);

useDialogLifecycle(isOpen, dialogRef, () => {
  reloadButtonRef.value?.focus();
});
</script>

<template>
  <dialog
    ref="dialogRef"
    class="modal webcli-dialog webcli-session-ended-dialog p-0"
    role="alertdialog"
    aria-labelledby="session-ended-title"
    aria-describedby="session-ended-description"
    @cancel.prevent
  >
    <div class="modal-content">
      <div class="modal-header">
        <h5 id="session-ended-title" class="modal-title">
          {{ reason === 'replaced' ? 'WebCLI opened in another window' : 'Session expired' }}
        </h5>
      </div>
      <div id="session-ended-description" class="modal-body">
        <template v-if="reason === 'replaced'">
          <p>The WebCLI of your session was opened in another browser tab or window and is now connected there.</p>
          <p class="mb-0">Reload this page to continue working with the WebCLI here.</p>
        </template>
        <template v-else>
          <p>
            Your session has ended, for example because it timed out or because it was used from another network
            address.
          </p>
          <p class="mb-0">Reload this page to sign in again. Commands that were already started may still be running.</p>
        </template>
      </div>
      <div class="modal-footer">
        <button ref="reloadButtonRef" type="button" class="btn btn-primary" @click="emit('reload')">
          <i class="fa fa-refresh" aria-hidden="true"></i> Reload page
        </button>
      </div>
    </div>
  </dialog>
</template>
