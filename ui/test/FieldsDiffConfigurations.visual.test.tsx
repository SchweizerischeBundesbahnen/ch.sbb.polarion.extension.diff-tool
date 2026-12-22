import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render } from 'vitest-browser-react';
import { page } from 'vitest/browser';
import App from '../src/App';
import { installFetchMock } from './mockFetch';
import { settleBeforeCapture, settleLayout } from './visualHelpers';

// Docker-only snapshot of the Fields Diff Configurations page: the configurations pane, the hint, and the
// Available/Selected dual listbox with the document types after a field which only some types have.

const origUrl = window.location.pathname + window.location.search;

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  window.history.replaceState({}, '', origUrl);
});

const FIELDS = [
  { key: 'approver', name: 'Approver', documentTypes: ['Specification', 'Report'] },
  { key: 'docOwner', name: 'Document owner', documentTypes: [] },
  { key: 'reviewDate', name: 'Review date', documentTypes: ['Specification'] },
  { key: 'scope', name: 'Scope', documentTypes: [] },
];

function routes() {
  return [
    { method: 'GET', match: /\/document-fields$/, json: FIELDS },
    { method: 'GET', match: /\/extension\/info$/, json: { version: { bundleBuildTimestamp: '2026-07-01 10:00' } } },
    {
      method: 'GET',
      match: /\/settings\/fields-diff\/names\?/,
      json: [
        { name: 'Default', scope: 'project/elibrary/' },
        { name: 'Specs', scope: 'project/elibrary/' },
      ],
    },
    {
      method: 'GET',
      match: /\/names\/[^/]+\/content/,
      json: { diffFields: ['approver', 'scope'], bundleTimestamp: '2026-07-01 10:00' },
    },
    { method: 'GET', match: /\/default-content$/, json: { diffFields: [] } },
  ];
}

async function renderPage() {
  installFetchMock(routes());
  window.history.replaceState({}, '', '?feature=fields-diff-configurations&embedded=true&scope=project/elibrary/');
  render(<App />);

  await vi.waitFor(() => expect(document.querySelectorAll('#selected-fields option').length).toBe(2));
  await vi.waitFor(() => expect(document.querySelectorAll('#available-fields option').length).toBe(2));
}

async function snapshot(name: string) {
  const app = document.querySelector('.app') as HTMLElement;
  await settleLayout();
  await page.viewport(1280, Math.ceil(app.scrollHeight) + 40);
  await settleBeforeCapture();
  await expect(page.elementLocator(app)).toMatchScreenshot(name);
}

describe.skipIf(!__PIXEL_REFERENCES__)('Fields Diff Configurations page visual', () => {
  it('loaded (configurations pane, hint, transfer list with document types)', async () => {
    await renderPage();

    await snapshot('fields-diff-configurations-loaded');
  });
});
