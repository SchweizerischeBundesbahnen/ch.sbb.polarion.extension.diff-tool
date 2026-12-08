import { pageViolations } from '@sbb-polarion/react-sbb-polarion/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup } from 'vitest-browser-react';
import WorkItemsPage from '../src/pages/WorkItemsPage';
import {
  SERVER_RENDERED,
  fixture,
  openControlPane,
  renderViewer,
  restoreUrl,
  shoot,
  switchToUnified,
} from './viewerHarness';

// Docker-only snapshots of the work items diff viewer, the workitems.html entry. It pairs work items
// selected by a query rather than by their place in a document, and renders its own copy of the pair
// row: components/workitems/WorkItemsPairDiff.jsx, a sibling of the documents one.

const WORKITEMS_URL =
  '/workitems?sourceProjectId=elibrary&targetProjectId=elibrary&linkRole=relates_to&configuration=Default' +
  '&sourceRecordsPerPage=20&sourcePage=1&config=Default&ids=1';

function renderWorkItems() {
  renderViewer(
    WORKITEMS_URL,
    [
      { method: 'POST', match: /\/diff\/workitems-pairs$/, json: fixture('workItems-pairs.json') ?? {} },
      { method: 'POST', match: /\/diff\/detached-workitems$/, json: fixture('detached-workitems.json') ?? {} },
    ],
    <WorkItemsPage />,
  );
}

/** Work items whose pair does not differ, and no source work item with redundant counterparts. */
function renderWorkItemsWithoutDifferences() {
  const pairs = structuredClone(fixture('workItems-pairs.json')) as { leftWorkItemIdsWithRedundancy: string[] };
  pairs.leftWorkItemIdsWithRedundancy = [];
  const pairDiff = { ...(fixture('detached-workitems.json') as object), fieldDiffs: [] };
  renderViewer(
    WORKITEMS_URL,
    [
      { method: 'POST', match: /\/diff\/workitems-pairs$/, json: pairs },
      { method: 'POST', match: /\/diff\/detached-workitems$/, json: pairDiff },
    ],
    <WorkItemsPage />,
  );
}

/** The merge pane shows the notice a second after the diff loads: wait for it, or a capture depends on the timing. */
const noDifferencesShown = () =>
  vi.waitFor(
    () => {
      const pane = document.querySelector<HTMLElement>('.header .merge-pane.merge-pane-no-differences');
      expect(pane?.style.display).toBe('flex');
    },
    { timeout: 10000 },
  );

async function loaded() {
  await vi.waitFor(() => expect(document.querySelector('.header .merge-pane')).not.toBeNull(), { timeout: 10000 });
  await vi.waitFor(() => expect(document.querySelectorAll('.wi-diff').length).toBeGreaterThan(0));

  // The sample pairs include a source work item with two counterparts, so the page opens over its
  // redundancy notice. That state is worth a reference of its own; these two are about the diff
  // underneath it, which the dialog's backdrop otherwise greys out.
  await vi.waitFor(() => expect(document.querySelector('[data-testid="redundancy-modal"]')).not.toBeNull());
  (document.querySelector('[data-testid="redundancy-modal-cancel-button"]') as HTMLButtonElement).click();
  await vi.waitFor(() =>
    expect(getComputedStyle(document.querySelector('[data-testid="redundancy-modal"]') as HTMLElement).display).toBe(
      'none',
    ),
  );
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  restoreUrl();
});

describe.skipIf(!__PIXEL_REFERENCES__)('Work items diff viewer visual', () => {
  it('the redundancy notice the page opens over', async () => {
    renderWorkItems();
    await vi.waitFor(() => expect(document.querySelector('[data-testid="redundancy-modal"]')).not.toBeNull(), {
      timeout: 10000,
    });
    await vi.waitFor(() => expect(document.querySelectorAll('.wi-diff').length).toBeGreaterThan(0));
    await shoot('workitems-redundancy-notice');
  });

  it('loaded, with the merge pane and the paired work items', async () => {
    renderWorkItems();
    await loaded();
    await shoot('workitems-diff');
  });

  it('configuration pane expanded, over the diff', async () => {
    renderWorkItems();
    await loaded();
    await openControlPane();
    await shoot('workitems-diff-control-pane');
  });

  it('the "No differences" notice of work items which do not differ', async () => {
    renderWorkItemsWithoutDifferences();
    await noDifferencesShown();
    await shoot('workitems-diff-no-differences');
  });

  it('unified view', async () => {
    renderWorkItems();
    await loaded();
    await switchToUnified();
    await shoot('workitems-diff-unified');
  });
});

// Not Docker-only, unlike the visual suite above: an accessibility scan compares no pixels.
describe('Work items diff viewer, accessibility', () => {
  it('has no WCAG A/AA violations with the redundancy notice open', async () => {
    renderWorkItems();
    await vi.waitFor(() => expect(document.querySelector('[data-testid="redundancy-modal"]')).not.toBeNull(), {
      timeout: 10000,
    });
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the paired work items shown', async () => {
    renderWorkItems();
    await loaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the "No differences" notice', async () => {
    renderWorkItemsWithoutDifferences();
    await noDifferencesShown();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations in the unified view', async () => {
    renderWorkItems();
    await loaded();
    await switchToUnified();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });
});
