import { pageViolations } from '@sbb-polarion/react-sbb-polarion/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup } from 'vitest-browser-react';
import { userEvent } from 'vitest/browser';
import DocumentsPage from '../src/pages/DocumentsPage';
import { jsonResponse } from './mockFetch';
import {
  SERVER_RENDERED,
  fixture,
  openControlPane,
  openDialog,
  pairDiff,
  renderViewer,
  restoreUrl,
  shoot,
  switchToUnified,
} from './viewerHarness';

// Docker-only snapshots of the documents diff viewer: the work item pairs with their merge tickers and
// pair toggles, and the same page with the configuration pane open over it.

const DOCUMENTS_URL =
  '/documents?sourceProjectId=elibrary&sourceSpaceId=Specification&sourceDocument=Catalog%20Specification' +
  '&targetProjectId=drivepilot&targetSpaceId=Design&targetDocument=Catalog%20Design&linkRole=relates_to';

function renderDocuments() {
  renderViewer(
    DOCUMENTS_URL,
    [
      { method: 'POST', match: /\/diff\/documents$/, json: fixture('documents-diff.json') ?? {} },
      { method: 'POST', match: /\/diff\/document-workitems$/, respond: pairDiff },
    ],
    <DocumentsPage />,
  );
}

/**
 * One pair answered with field issues on its Description.
 *
 * No fixture in e2e/fixtures carries an issue on any field, so the whole diff-issues state, the red
 * header and the popup listing the reasons, has never been rendered by any suite. The server does
 * return them, so the state is real; the sample data simply has none. Synthesized here rather than
 * added to e2e/fixtures, so the Playwright suite keeps asserting exactly what it asserts today.
 */
function pairDiffWithFieldIssues(url: string, init?: RequestInit): Response {
  const body = JSON.parse((init?.body as string) ?? '{}');
  if (body.leftWorkItem?.id !== 'EL-4977') {
    return pairDiff(url, init);
  }
  const data = structuredClone(fixture('EL-4977_DP-11559.json')) as {
    fieldDiffs: { id: string; issues: string[] }[];
  };
  data.fieldDiffs.find((field) => field.id === 'description')!.issues = [
    'Referenced work item EL-90001 has no counterpart in the target project.',
    'An image in the rich text is not attached to the target document.',
  ];
  return jsonResponse(data);
}

function renderDocumentsWithFieldIssues() {
  renderViewer(
    DOCUMENTS_URL,
    [
      { method: 'POST', match: /\/diff\/documents$/, json: fixture('documents-diff.json') ?? {} },
      { method: 'POST', match: /\/diff\/document-workitems$/, respond: pairDiffWithFieldIssues },
    ],
    <DocumentsPage />,
  );
}

/** The same two documents with no work item pair differing, so the viewer shows its "No differences" notice. */
function renderDocumentsWithoutDifferences() {
  renderViewer(
    DOCUMENTS_URL,
    [
      { method: 'POST', match: /\/diff\/documents$/, json: fixture('documents-diff.json') ?? {} },
      { method: 'POST', match: /\/diff\/document-workitems$/, respond: () => jsonResponse({ fieldDiffs: [] }) },
    ],
    <DocumentsPage />,
  );
}

/**
 * The same diff with spaces which have a title of their own, so the header shows the title with the ID muted
 * after it. The fixtures in e2e/fixtures give every space its ID as its title, which shows the ID alone.
 */
function renderDocumentsWithSpaceTitles() {
  const diff = structuredClone(fixture('documents-diff.json')) as {
    leftDocument: { spaceTitle: string };
    rightDocument: { spaceTitle: string };
  };
  diff.leftDocument.spaceTitle = 'Requirements Specification';
  diff.rightDocument.spaceTitle = 'Design Documents';
  renderViewer(
    DOCUMENTS_URL,
    [
      { method: 'POST', match: /\/diff\/documents$/, json: diff },
      { method: 'POST', match: /\/diff\/document-workitems$/, respond: pairDiff },
    ],
    <DocumentsPage />,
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

/** The same two documents compared by their document fields, their content or their layouts (`compareAs`). */
function renderDocumentsAs(compareAs: 'Fields' | 'Content' | 'Layout') {
  const endpoint = `documents-${compareAs.toLowerCase()}`;
  renderViewer(
    `${DOCUMENTS_URL}&config=Default&compareAs=${compareAs}`,
    [{ method: 'POST', match: new RegExp(`/diff/${endpoint}$`), json: fixture(`${endpoint}.json`) ?? {} }],
    <DocumentsPage />,
  );
}

/**
 * The content of one pair whose region below the anchor holds a wiki block between two paragraphs, so it is three
 * blocks: document text, the wiki block, document text. Each is diffed and selected on its own, the wiki block is
 * labelled, and a line separates one block from the next. The other pairs of the fixture are left out, so the
 * capture shows the blocks rather than a long page of plain text regions.
 */
/**
 * The diffs of a block in which one word changed, in the shape the server returns them: each side holds both words,
 * the source word marked removed and the target word added on the right, and the classes swapped on the left.
 */
function blockDiff(before: string, sourceWord: string, targetWord: string, after: string) {
  const span = (className: string, word: string) => `<span class="${className}">${word}</span>`;
  return {
    leftDiff: before + span('diff-html-added', targetWord) + span('diff-html-removed', sourceWord) + after,
    rightDiff: before + span('diff-html-removed', sourceWord) + span('diff-html-added', targetWord) + after,
  };
}

function renderContentWithWikiBlock() {
  const diff = structuredClone(fixture('documents-content.json')) as {
    pairedContentAnchors: {
      leftAnchor?: { id: string };
      blocksAbove: unknown[];
      blocksBelow: unknown[];
    }[];
  };
  const pair = diff.pairedContentAnchors.find((anchorsPair) => anchorsPair.leftAnchor?.id === 'EL-63012')!;
  pair.blocksAbove = [];
  pair.blocksBelow = [
    { index: 0, kind: 'TEXT', ...blockDiff('<p>The catalog lists every ', 'book ', 'title ', 'of the library.</p>') },
    {
      index: 1,
      kind: 'WIKI',
      ...blockDiff(
        '<table class="polarion-table"><tr><th>Field</th><th>Value</th></tr><tr><td>Loan period</td><td>',
        '14 ',
        '21 ',
        'days</td></tr></table>',
      ),
    },
    { index: 2, kind: 'TEXT', ...blockDiff('<p>A reader can ', 'reserve ', 'hold ', 'a title on loan.</p>') },
  ];
  diff.pairedContentAnchors = [pair];
  renderViewer(
    `${DOCUMENTS_URL}&config=Default&compareAs=Content`,
    [{ method: 'POST', match: /\/diff\/documents-content$/, json: diff }],
    <DocumentsPage />,
  );
}

async function wikiBlockLoaded() {
  await contentLoaded();
  await vi.waitFor(() => expect(document.querySelectorAll('.content-block')).toHaveLength(3));
}

/** Ticks the pair the merge specs in e2e/ merge, and asks to merge it. */
/**
 * Ticks a pair and asks to merge it: by default the pair the merge specs in e2e/ merge, or EL-156, which
 * has no counterpart in the target, so the merge creates a WorkItem and asks for the link role direction.
 */
async function openMergeConfirmation(pair = 'EL-4977_DP-11559') {
  // The toolbar shows once every pair has loaded. A pair still loading resets its selection when it is done.
  await vi.waitFor(
    () => expect(getComputedStyle(document.querySelector('.header .merge-pane') as HTMLElement).display).toBe('flex'),
    { timeout: 5000 },
  );
  const ticker = await vi.waitFor(() => {
    const box = document.querySelector<HTMLInputElement>(
      `[data-testid="${pair}"] .merge-ticker input[type="checkbox"]`,
    );
    expect(box).not.toBeNull();
    return box!;
  });
  ticker.click();
  const merge = await vi.waitFor(() => {
    const button = document.querySelector<HTMLButtonElement>('.merge-pane .merge-button .btn')!;
    expect(button.disabled).toBe(false);
    return button;
  });
  merge.click();
  await openDialog('Merge confirmation');
}

async function fieldsLoaded() {
  await vi.waitFor(
    () => expect(document.querySelector('[data-testid="version-field-diff"] .diff-viewer')).not.toBeNull(),
    { timeout: 10000 },
  );
}

async function contentLoaded() {
  await vi.waitFor(() => expect(document.querySelector('.header .merge-pane')).not.toBeNull(), { timeout: 10000 });
  await vi.waitFor(() => expect(document.querySelector('.diff-viewer .merge-ticker')).not.toBeNull());
  // The toolbar shows a second after the content: wait for it, or a capture depends on the timing.
  await vi.waitFor(
    () => expect(getComputedStyle(document.querySelector('.header .merge-pane') as HTMLElement).display).toBe('flex'),
    { timeout: 5000 },
  );
}

async function layoutLoaded() {
  await vi.waitFor(() => expect(document.querySelector('[data-testid="layout-requirement"]')).not.toBeNull(), {
    timeout: 10000,
  });
  // The toolbar shows a second after the layouts: wait for it, or a capture depends on the timing.
  await vi.waitFor(
    () => expect(getComputedStyle(document.querySelector('.header .merge-pane') as HTMLElement).display).toBe('flex'),
    { timeout: 5000 },
  );
}

async function loaded() {
  await vi.waitFor(() => expect(document.querySelector('.header .merge-pane')).not.toBeNull(), { timeout: 10000 });
  await vi.waitFor(() => expect(document.querySelectorAll('.wi-diff').length).toBeGreaterThan(0));
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  restoreUrl();
});

describe.skipIf(!__PIXEL_REFERENCES__)('Documents diff viewer visual', () => {
  it('loaded, with the merge pane and the work item pairs', async () => {
    renderDocuments();
    await loaded();
    await shoot('documents-diff');
  });

  it('header with space titles, each followed by its muted ID', async () => {
    renderDocumentsWithSpaceTitles();
    await loaded();
    await vi.waitFor(() => expect(document.querySelectorAll('.path .space-name .space-id')).toHaveLength(2));
    await shoot('documents-diff-space-titles');
  });

  it('configuration pane expanded, over the diff', async () => {
    renderDocuments();
    await loaded();
    await openControlPane();
    await shoot('documents-diff-control-pane');
  });

  // The same page as 'documents-diff-control-pane' with "Swap diff colors" ticked, so the two references
  // differ only in the highlight colors and the checkbox.
  it('diff colors swapped from the configuration pane', async () => {
    renderDocuments();
    await loaded();
    await openControlPane();

    const GREEN = 'rgb(204, 255, 204)';
    const RED = 'rgb(253, 198, 198)';
    const background = (selector: string) => {
      const element = document.querySelector(selector);
      expect(element).not.toBeNull();
      return getComputedStyle(element!).backgroundColor;
    };
    const added = '.diff-leaf.right .diff-html-added';
    const removed = '.diff-leaf.left .diff-html-removed';
    await vi.waitFor(() => expect(background(added)).toBe(GREEN));
    expect(background(removed)).toBe(RED);

    document.querySelector<HTMLInputElement>('#swap-colors')!.click();
    await vi.waitFor(() => expect(background(added)).toBe(RED));
    expect(background(removed)).toBe(GREEN);

    await shoot('documents-diff-swapped-colors');
  });

  it('unified view, the configuration pane closed again', async () => {
    renderDocuments();
    await loaded();
    await switchToUnified();
    await shoot('documents-diff-unified');
  });

  it('unified view with the diff colors swapped', async () => {
    renderDocuments();
    await loaded();
    await openControlPane();
    document.querySelector<HTMLInputElement>('#swap-colors')!.click();
    document.querySelector<HTMLButtonElement>('.control-pane .expand-button')!.click();
    await vi.waitFor(() => expect(document.querySelectorAll('.control-pane.expanded')).toHaveLength(0));
    await switchToUnified();
    await shoot('documents-diff-unified-swapped-colors');
  });

  it('the document fields in the unified view', async () => {
    renderDocumentsAs('Fields');
    await fieldsLoaded();
    await switchToUnified();
    await shoot('documents-fields-unified');
  });

  it('the document content in the unified view', async () => {
    renderDocumentsAs('Content');
    await contentLoaded();
    await switchToUnified();
    await shoot('documents-content-unified');
  });

  it('the document layouts, side by side', async () => {
    renderDocumentsAs('Layout');
    await layoutLoaded();
    await shoot('documents-layout');
  });

  it('the document layouts in the unified view', async () => {
    renderDocumentsAs('Layout');
    await layoutLoaded();
    await switchToUnified();
    await shoot('documents-layout-unified');
  });

  it('the document content, a wiki block between two paragraphs as blocks of their own', async () => {
    renderContentWithWikiBlock();
    await wikiBlockLoaded();
    await shoot('documents-content-wiki-block');
  });

  it('the document content, a wiki block between two paragraphs, in the unified view', async () => {
    renderContentWithWikiBlock();
    await wikiBlockLoaded();
    await switchToUnified();
    await shoot('documents-content-wiki-block-unified');
  });

  // The auxiliary dialogs, each over the page that raises it rather than on its own. What a dialog looks
  // like is only half of it: the other half is the backdrop over the page underneath, which is where a
  // change to the shared Modal shows up.

  it('the merge confirmation dialog, raised over a selected pair', async () => {
    renderDocuments();
    await loaded();

    // The merge button stays disabled until something is selected. The pair is named rather than taken
    // first: only a pair that actually has diffs renders a ticker that selects anything, and this is the
    // one the merge specs in e2e/ drive for the same reason.
    // Each pair fetches its own diff, and the ticker only appears once that pair has one, so the
    // checkbox is waited for rather than assumed present when the rows first render.
    const ticker = await vi.waitFor(() => {
      const box = document.querySelector<HTMLInputElement>(
        '[data-testid="EL-4977_DP-11559"] .merge-ticker input[type="checkbox"]',
      );
      expect(box).not.toBeNull();
      return box!;
    });
    ticker.click();
    const merge = await vi.waitFor(() => {
      const button = document.querySelector<HTMLButtonElement>('.merge-pane .merge-button .btn')!;
      expect(button.disabled).toBe(false);
      return button;
    });
    merge.click();

    await openDialog('Merge confirmation');
    await shoot('documents-diff-merge-confirmation');
  });

  it('the merge confirmation dialog, asking for the link role direction of a created WorkItem', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation('EL-156_NONE');
    await shoot('documents-diff-merge-confirmation-link-role-direction');
  });

  it('a field with issues, and the popup a keyboard user opens on it', async () => {
    renderDocumentsWithFieldIssues();
    await loaded();

    // useFocus opens the same popup the pointer does, which is the half of #684 that had no reference.
    const header = await vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('[data-testid="EL-4977_DP-11559"] .diff-header[tabindex]');
      expect(found).not.toBeNull();
      return found!;
    });
    header.focus();
    await vi.waitFor(() => expect(document.querySelector('.tooltip-container')).not.toBeNull());
    // Both issues are listed, not just the first: the popup is the only place they are readable.
    expect(document.querySelectorAll('.tooltip-container li')).toHaveLength(2);

    await shoot('documents-diff-field-issues');
  });

  it('a field with issues in the unified view, and its popup', async () => {
    renderDocumentsWithFieldIssues();
    await loaded();
    await switchToUnified();

    const header = await vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('[data-testid="EL-4977_DP-11559"] .diff-header[tabindex]');
      expect(found).not.toBeNull();
      return found!;
    });
    header.focus();
    await vi.waitFor(() => expect(document.querySelector('.tooltip-container')).not.toBeNull());

    await shoot('documents-diff-unified-field-issues');
  });

  it('the "No differences" notice in the merge pane of a diff without differences', async () => {
    renderDocumentsWithoutDifferences();
    await noDifferencesShown();
    await shoot('documents-diff-no-differences');
  });

  // The "Swap documents" dialog is deliberately not covered. DocumentsDiff only raises it above
  // PAIRS_COUNT_TO_ASK_SWAP_CONFIRMATION, which is 200, and documents-diff.json holds 19 pairs, so the
  // swap button goes straight through. Reaching it would mean a 200-pair fixture invented for one
  // screenshot, which is a worse trade than leaving that dialog to a behavioural test.
});

// Not Docker-only, unlike the visual suite above: an accessibility scan compares no pixels.
describe('Documents diff viewer, accessibility', () => {
  it('has no WCAG A/AA violations as loaded', async () => {
    renderDocuments();
    await loaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the "No differences" notice', async () => {
    renderDocumentsWithoutDifferences();
    await noDifferencesShown();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations in the layouts', async () => {
    renderDocumentsAs('Layout');
    await layoutLoaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations in the layouts, in the unified view', async () => {
    renderDocumentsAs('Layout');
    await layoutLoaded();
    await switchToUnified();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations in the unified view', async () => {
    renderDocuments();
    await loaded();
    await switchToUnified();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the configuration pane open', async () => {
    renderDocuments();
    await loaded();
    await openControlPane();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the merge confirmation open', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the merge confirmation asking for the link role direction', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation('EL-156_NONE');
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the merge report and its full log shown', async () => {
    renderViewer(
      DOCUMENTS_URL,
      [
        { method: 'POST', match: /\/diff\/documents$/, json: fixture('documents-diff.json') ?? {} },
        { method: 'POST', match: /\/diff\/document-workitems$/, respond: pairDiff },
        { method: 'POST', match: /\/merge\/documents$/, json: fixture('EL-4977_DP-11559_merge.json') ?? {} },
      ],
      <DocumentsPage />,
    );
    await loaded();
    await openMergeConfirmation();
    document.querySelector<HTMLButtonElement>('[data-testid="merge-confirmation-modal-action-button"]')!.click();
    await openDialog('Merge Report');
    document.querySelector<HTMLButtonElement>('[data-testid="see-full-log"]')!.click();
    await vi.waitFor(() => expect(document.querySelector('[data-testid="merge-result-modal"] pre')).not.toBeNull());
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with the alert of a comparison that could not be loaded', async () => {
    renderViewer(
      DOCUMENTS_URL,
      [{ method: 'POST', match: /\/diff\/documents$/, status: 500, json: { message: 'Polarion is not available' } }],
      <DocumentsPage />,
    );
    await vi.waitFor(() => expect(document.querySelector('[data-testid="app-alert-title"]')).not.toBeNull(), {
      timeout: 10000,
    });
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations comparing the document fields', async () => {
    renderDocumentsAs('Fields');
    await fieldsLoaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations comparing the document fields in the unified view', async () => {
    renderDocumentsAs('Fields');
    await fieldsLoaded();
    await switchToUnified();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations comparing the document content', async () => {
    renderDocumentsAs('Content');
    await contentLoaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations comparing document content split into blocks at a wiki block', async () => {
    renderContentWithWikiBlock();
    await wikiBlockLoaded();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('names the checkbox of each block after the block', async () => {
    renderContentWithWikiBlock();
    await wikiBlockLoaded();
    const checkboxes = document.querySelectorAll(
      '[data-testid="EL-63012_DP-1154"] .merge-ticker input[type="checkbox"]',
    );
    expect(Array.from(checkboxes).map((checkbox) => checkbox.getAttribute('aria-label'))).toEqual([
      'Select the document text below EL-63012 (block 1) for merge',
      'Select the wiki block below EL-63012 (block 2) for merge',
      'Select the document text below EL-63012 (block 3) for merge',
    ]);
  });

  it('has no WCAG A/AA violations comparing the document content in the unified view', async () => {
    renderDocumentsAs('Content');
    await contentLoaded();
    await switchToUnified();
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with a field issue popup open in the unified view', async () => {
    renderDocumentsWithFieldIssues();
    await loaded();
    await switchToUnified();
    const header = await vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('[data-testid="EL-4977_DP-11559"] .diff-header[tabindex]');
      expect(found).not.toBeNull();
      return found!;
    });
    header.focus();
    await vi.waitFor(() => expect(document.querySelector('.tooltip-container')).not.toBeNull());
    // The popup is in a portal, out of the pair, and still names the field it describes.
    expect(header).toHaveAccessibleDescription(/EL-90001/);
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  it('has no WCAG A/AA violations with a field issue popup open', async () => {
    renderDocumentsWithFieldIssues();
    await loaded();
    const header = await vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('[data-testid="EL-4977_DP-11559"] .diff-header[tabindex]');
      expect(found).not.toBeNull();
      return found!;
    });
    header.focus();
    await vi.waitFor(() => expect(document.querySelector('.tooltip-container')).not.toBeNull());
    expect(await pageViolations({ exclude: SERVER_RENDERED })).toEqual([]);
  });

  // Axe does not require role="dialog" on a modal, so the scans above pass without it.
  it('exposes the merge confirmation as a modal dialog named by its title', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation();
    const dialog = document.querySelector('[data-testid="merge-confirmation-modal"] .modal-dialog');
    expect(dialog).toHaveAttribute('role', 'dialog');
    expect(dialog).toHaveAttribute('aria-modal', 'true');
    expect(dialog).toHaveAccessibleName('Merge confirmation');
  });

  it('keeps Tab and Shift+Tab inside the merge confirmation', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation();
    const modal = document.querySelector<HTMLElement>('[data-testid="merge-confirmation-modal"]')!;
    const close = modal.querySelector<HTMLButtonElement>('.btn-close')!;
    const merge = modal.querySelector<HTMLButtonElement>('[data-testid="merge-confirmation-modal-action-button"]')!;
    await vi.waitFor(() => expect(document.activeElement).toBe(close));

    merge.focus();
    await userEvent.keyboard('{Tab}');
    expect(document.activeElement).toBe(close);
    await userEvent.keyboard('{Shift>}{Tab}{/Shift}');
    expect(document.activeElement).toBe(merge);
  });

  it('reports the loading progress it shows', async () => {
    renderDocuments();
    await loaded();
    const progress = document.querySelector('[role="progressbar"]');
    expect(progress).toHaveAccessibleName('Diff data loading');
    await vi.waitFor(() => expect(progress).toHaveAttribute('aria-valuenow', '100'));
  });

  it('exposes a document heading at its outline level, and a work item not at all', async () => {
    renderDocuments();
    await loaded();
    const header = (pair: string) => document.querySelector<HTMLElement>(`[data-testid="${pair}"] .wi-header.left`);
    await vi.waitFor(() => expect(header('EL-145_DP-11550')).not.toBeNull());
    expect(header('EL-183_DP-11545')).toHaveAttribute('aria-level', '1');
    expect(header('EL-145_DP-11550')).toHaveAttribute('role', 'heading');
    expect(header('EL-145_DP-11550')).toHaveAttribute('aria-level', '2');
    expect(header('EL-101_DP-11551')).not.toHaveAttribute('role');
  });

  // Neither axe nor jsx-a11y would catch a regression here: axe accepts a label that names only the hidden
  // native <select>, even when react-sbb-polarion's visible trigger ends up without a name.
  it('names the link role direction combobox after its label', async () => {
    renderDocuments();
    await loaded();
    await openMergeConfirmation('EL-156_NONE');
    const trigger = await vi.waitFor(() => {
      const found = document.querySelector('#link-role-direction + .searchable-dropdown .sd-trigger');
      expect(found).not.toBeNull();
      return found!;
    });
    expect(trigger).toHaveAccessibleName('Link role direction for created WorkItems:');
  });
});
