import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, renderHook } from 'vitest-browser-react';
import useSelectedConfiguration from '../src/admin/useSelectedConfiguration';

// The guard of the diff configuration pages: a load started for one configuration must not reach the form
// once another configuration is selected.

afterEach(() => {
  cleanup();
});

/** A load which settles only when the test says so. */
function heldLoad<T>() {
  let resolve: (value: T) => void = () => {};
  let reject: (error: Error) => void = () => {};
  const promise = new Promise<T>((onResolve, onReject) => {
    resolve = onResolve;
    reject = onReject;
  });
  return { load: () => promise, resolve: resolve, reject: reject };
}

async function selectedOn(name: string) {
  const hook = await renderHook(() => useSelectedConfiguration());
  await hook.act(() => hook.result.current.selectConfiguration(name));
  return hook;
}

describe('useSelectedConfiguration', () => {
  it('tells which configuration is selected', async () => {
    const hook = await selectedOn('A');

    expect(hook.result.current.selectedConfiguration).toBe('A');
  });

  it('hands a load on while its configuration stays selected', async () => {
    const hook = await selectedOn('A');
    const onLoaded = vi.fn();
    const onFailed = vi.fn();

    await hook.result.current.whileSelected(() => Promise.resolve('content'), onLoaded, onFailed);

    expect(onLoaded).toHaveBeenCalledWith('content');
    expect(onFailed).not.toHaveBeenCalled();
  });

  it('hands a failure on while its configuration stays selected', async () => {
    const hook = await selectedOn('A');
    const onLoaded = vi.fn();
    const onFailed = vi.fn();
    const failure = new Error('not readable');

    await hook.result.current.whileSelected(() => Promise.reject(failure), onLoaded, onFailed);

    expect(onFailed).toHaveBeenCalledWith(failure);
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it('drops a load which settles after another configuration was selected', async () => {
    const hook = await selectedOn('A');
    const onLoaded = vi.fn();
    const held = heldLoad<string>();

    const loading = hook.result.current.whileSelected(held.load, onLoaded, vi.fn());
    await hook.act(() => hook.result.current.selectConfiguration('B'));
    held.resolve('content of A');
    await loading;

    expect(onLoaded).not.toHaveBeenCalled();
  });

  it('drops a failure which arrives after another configuration was selected', async () => {
    const hook = await selectedOn('A');
    const onFailed = vi.fn();
    const held = heldLoad<string>();

    const loading = hook.result.current.whileSelected(held.load, vi.fn(), onFailed);
    await hook.act(() => hook.result.current.selectConfiguration('B'));
    held.reject(new Error('not readable'));
    await loading;

    expect(onFailed).not.toHaveBeenCalled();
  });

  it('drops a load when its configuration was left and selected again meanwhile', async () => {
    const hook = await selectedOn('A');
    const onLoaded = vi.fn();
    const held = heldLoad<string>();

    const loading = hook.result.current.whileSelected(held.load, onLoaded, vi.fn());
    await hook.act(() => hook.result.current.selectConfiguration('B'));
    await hook.act(() => hook.result.current.selectConfiguration('A'));
    held.resolve('content of A');
    await loading;

    expect(onLoaded).not.toHaveBeenCalled();
  });

  it('keeps a load when the same configuration is reported again', async () => {
    const hook = await selectedOn('A');
    const onLoaded = vi.fn();
    const held = heldLoad<string>();

    const loading = hook.result.current.whileSelected(held.load, onLoaded, vi.fn());
    await hook.act(() => hook.result.current.selectConfiguration('A'));
    held.resolve('content of A');
    await loading;

    expect(onLoaded).toHaveBeenCalledWith('content of A');
  });
});
