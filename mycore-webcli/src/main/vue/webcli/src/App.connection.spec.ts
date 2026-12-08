import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { nextTick } from 'vue';
import type { VueWrapper } from '@vue/test-utils';

import { getCurrentTransport, mountApp } from '@/test/helpers/appTestHarness';
import { cleanupDomTestEnvironment, setupDomTestEnvironment } from '@/test/helpers/domMocks';

describe('WebCLI app connection handling', () => {
  let wrapper: VueWrapper | null = null;

  beforeEach(() => {
    setupDomTestEnvironment();
  });

  afterEach(() => {
    wrapper?.unmount();
    wrapper = null;
    cleanupDomTestEnvironment();
    vi.restoreAllMocks();
  });

  function sessionDialog(): HTMLDialogElement {
    const dialog = document.querySelector<HTMLDialogElement>('dialog.webcli-session-ended-dialog');
    if (!dialog) {
      throw new Error('session dialog not rendered');
    }
    return dialog;
  }

  it('does not show a stale running command while the connection is lost', async () => {
    wrapper = await mountApp();
    const transport = getCurrentTransport();
    transport.emit({ type: 'connection', state: 'open', reconnected: false });
    transport.emit({ type: 'currentCommand', value: 'process resource demo.txt' });
    await nextTick();
    expect(wrapper.find('#current-command').text()).toContain('Currently running command:');

    transport.emit({ type: 'connection', state: 'reconnecting' });
    await nextTick();

    expect(wrapper.find('.webcli-connection-lost').exists()).toBe(true);
    expect(wrapper.find('#current-command').text()).toContain('Last known command (status unknown):');
    expect(wrapper.find('#current-command .loader').exists()).toBe(false);

    transport.emit({ type: 'connection', state: 'open', reconnected: true });
    transport.emit({ type: 'currentCommand', value: '' });
    await nextTick();

    expect(wrapper.find('.webcli-connection-lost').exists()).toBe(false);
    expect(wrapper.find('#current-command').text()).toContain('No command running currently.');
  });

  it('does not claim a lost connection when the first connection fails', async () => {
    wrapper = await mountApp();
    const transport = getCurrentTransport();

    transport.emit({ type: 'connection', state: 'unreachable' });
    await nextTick();

    const banner = wrapper.find('.webcli-connection-lost');
    expect(banner.exists()).toBe(true);
    expect(banner.text()).toContain('Cannot connect to the server');
    expect(banner.text()).not.toContain('lost');

    transport.emit({ type: 'connection', state: 'open', reconnected: false });
    await nextTick();
    expect(wrapper.find('.webcli-connection-lost').exists()).toBe(false);
  });

  it.each([
    ['sessionExpired', 'Session expired'],
    ['replaced', 'WebCLI opened in another window'],
  ] as const)('opens a dialog asking to reload the page when the connection ends with %s', async (state, title) => {
    wrapper = await mountApp();
    const reload = vi.fn();
    vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, reload });
    expect(sessionDialog().open).toBe(false);

    getCurrentTransport().emit({ type: 'connection', state });
    await nextTick();
    await nextTick();

    expect(sessionDialog().open).toBe(true);
    expect(sessionDialog().textContent).toContain(title);
    const reloadButton = sessionDialog().querySelector<HTMLButtonElement>('.modal-footer button');
    expect(document.activeElement).toBe(reloadButton);

    reloadButton?.click();
    expect(reload).toHaveBeenCalledTimes(1);
  });
});
