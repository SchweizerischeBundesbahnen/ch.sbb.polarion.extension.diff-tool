import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup } from 'vitest-browser-react';
import DocumentsPage from '../src/pages/DocumentsPage';
import { jsonResponse } from './mockFetch';
import { fixture, openDialog, renderViewer, restoreUrl } from './viewerHarness';

// The Layout mode of the documents viewer: the work item layouts of both documents, paired by type, with the
// fields of a layout matched by position. Only rows which differ can be selected, and a layout of one document
// only is selected as a whole.

const LAYOUT_URL =
  '/documents?sourceProjectId=elibrary&sourceSpaceId=Specification&sourceDocument=Catalog%20Specification' +
  '&targetProjectId=drivepilot&targetSpaceId=Design&targetDocument=Catalog%20Design&config=Default&compareAs=Layout';

interface LayoutsData {
  pairedLayouts: { typeId: string }[];
}

const layoutDiff = () => structuredClone(fixture('documents-layout.json')) as LayoutsData;

function renderLayout(
  diff: unknown = layoutDiff(),
  mergeResult: unknown = fixture('documents-layout-merge.json'),
  url = LAYOUT_URL,
) {
  renderViewer(
    url,
    [
      { method: 'POST', match: /\/diff\/documents-layout$/, json: diff },
      { method: 'POST', match: /\/merge\/documents-layout$/, json: mergeResult },
    ],
    <DocumentsPage />,
  );
}

async function layoutLoaded() {
  await vi.waitFor(
    () => expect(getComputedStyle(document.querySelector('.header .merge-pane') as HTMLElement).display).toBe('flex'),
    { timeout: 5000 },
  );
}

const row = (testId: string) => document.querySelector<HTMLElement>(`[data-testid="${testId}"]`);
const rowTicker = (testId: string) => row(testId)?.querySelector<HTMLInputElement>('.merge-ticker input') ?? null;
const layoutTickers = () => document.querySelectorAll('#diff-body .layout-diff input[type="checkbox"]');
const headerTicker = (typeId: string) =>
  document.querySelector<HTMLInputElement>(`[data-testid="layout-${typeId}"] > .header .merge-ticker input`);

const requestsTo = (path: RegExp) =>
  vi.mocked(fetch).mock.calls.filter(([input]) => path.test(typeof input === 'string' ? input : input.toString()));

/** Asks to merge the selection and confirms it. The button is enabled once the selection is counted. */
async function confirmMerge() {
  const button = await vi.waitFor(() => {
    const found = document.querySelector<HTMLButtonElement>('.merge-pane .merge-button .btn')!;
    expect(found.disabled).toBe(false);
    return found;
  });
  button.click();
  await openDialog('Merge confirmation');
  document.querySelector<HTMLButtonElement>('[data-testid="merge-confirmation-modal-action-button"]')!.click();
}

async function merge() {
  await confirmMerge();
  await openDialog('Merge Report');
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  restoreUrl();
});

describe('Layout diff', () => {
  it('pairs the layouts by type and matches their fields by position', async () => {
    renderLayout();
    await layoutLoaded();

    expect(document.querySelector('.app-title')).toHaveTextContent('Documents (Layout)');
    expect(document.querySelectorAll('.layout-diff')).toHaveLength(4);
    expect(row('layout-requirement')!.querySelector('[data-testid="left-layout-type"]')).toHaveTextContent(
      'Requirement (requirement)',
    );
    expect(row('requirement-label')).toHaveTextContent('Label: Requirement');
    expect(row('requirement-layouter')).toHaveTextContent('Content: Description (paragraph)');
    expect(row('requirement-hidden')).toHaveTextContent('Hidden: yes');
    expect(row('requirement-noPageBreak')).toHaveTextContent('No page breaks: no');
    expect(row('requirement-fieldsAtEnd-1')).toHaveTextContent('2. Status (status), Icon and Text');
    expect(row('requirement-fieldsAtEnd-2')).toHaveTextContent('roles: relates_to, depends_on');
    expect(row('requirement-sidebarFields-0')).toHaveTextContent('1. Assignee (assignee)');
    const headings = [...row('layout-requirement')!.querySelectorAll('.layout-group-label')].map(
      (label) => label.textContent,
    );
    expect(headings).toEqual(['Layout properties', 'Fields at start', 'Fields at end', 'Fields in sidebar']);
    // A type without a name in its project is shown by its ID alone
    expect(row('layout-issue')!.querySelector('[data-testid="right-layout-type"]')!.textContent).toBe('issue');
  });

  it('offers a checkbox for each difference only', async () => {
    renderLayout();
    await layoutLoaded();

    // requirement: content, hidden, fields at end 2-4, sidebar 1; task and issue: their whole layout
    expect(layoutTickers()).toHaveLength(8);
    expect(rowTicker('requirement-layouter')).not.toBeNull();
    expect(rowTicker('requirement-fieldsAtEndAsTable')).toBeNull();
    expect(rowTicker('requirement-hidden')).not.toBeNull();
    expect(rowTicker('requirement-label')).toBeNull();
    expect(rowTicker('requirement-noPageBreak')).toBeNull();
    expect(rowTicker('requirement-fieldsAtStart-0')).toBeNull();
    expect(rowTicker('requirement-fieldsAtEnd-0')).toBeNull();
    expect(headerTicker('requirement')).toBeNull();
    expect(headerTicker('task')).not.toBeNull();
    expect(rowTicker('task-layouter')).toBeNull();
    expect(headerTicker('heading')).toBeNull();
  });

  it('merges the selected differences, grouped by type, along with the revisions they were found in', async () => {
    renderLayout();
    await layoutLoaded();

    rowTicker('requirement-layouter')!.click();
    rowTicker('requirement-fieldsAtEnd-2')!.click();
    rowTicker('requirement-sidebarFields-0')!.click();
    headerTicker('task')!.click();
    await vi.waitFor(() =>
      expect(document.querySelector('[data-testid="selection-count"]')).toHaveTextContent('4 selected'),
    );
    expect(row('requirement-layouter')).toHaveClass('selected');
    expect(row('layout-task')).toHaveClass('selected');
    await merge();

    const [, init] = requestsTo(/\/merge\/documents-layout$/)[0];
    const body = JSON.parse(init!.body as string);
    expect(body.mergeDirection).toBe(0);
    expect(body.leftDocument.moduleXmlRevision).toBe('1001');
    expect(body.rightDocument.moduleXmlRevision).toBe('2002');
    expect(body.layouts).toEqual([
      {
        typeId: 'requirement',
        label: false,
        layouter: true,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fieldsAtStart: [],
        fieldsAtEnd: [2],
        sidebarFields: [0],
      },
      {
        typeId: 'task',
        label: false,
        layouter: false,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fieldsAtStart: [],
        fieldsAtEnd: [],
        sidebarFields: [],
      },
    ]);
    expect(document.querySelector('[data-testid="merge-completed-with-result"]')).not.toBeNull();
    // A layout merge changes no structure of the document, so the confirmation says nothing of it
    expect(document.querySelector('[data-testid="merge-confirmation-structural-changes-warning"]')).toBeNull();
  });

  it('reloads the diff once the merge report is closed, with nothing selected', async () => {
    renderLayout();
    await layoutLoaded();
    rowTicker('requirement-layouter')!.click();
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(true));
    await merge();

    document.querySelector<HTMLButtonElement>('[data-testid="merge-result-modal-cancel-button"]')!.click();

    await vi.waitFor(() => expect(requestsTo(/\/diff\/documents-layout$/)).toHaveLength(2));
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(false));
  });

  it('selects every difference with "Select all"', async () => {
    renderLayout();
    await layoutLoaded();

    document.querySelector<HTMLInputElement>('.merge-pane .select-all input')!.click();

    await vi.waitFor(() =>
      expect(document.querySelector('[data-testid="selection-count"]')).toHaveTextContent('8 selected'),
    );
    layoutTickers().forEach((ticker) => expect((ticker as HTMLInputElement).checked).toBe(true));
  });

  it('says so if the target document changed since the diff', async () => {
    renderLayout(layoutDiff(), { success: false, targetModuleHasStructuralChanges: true });
    await layoutLoaded();
    rowTicker('requirement-layouter')!.click();
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(true));

    await merge();

    expect(document.querySelector('[data-testid="merge-aborted"]')).not.toBeNull();
  });

  it('says so if the source document changed since the diff', async () => {
    renderLayout(layoutDiff(), { success: false, sourceModuleHasStructuralChanges: true });
    await layoutLoaded();
    rowTicker('requirement-layouter')!.click();
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(true));

    await merge();

    expect(document.querySelector('[data-testid="merge-aborted-source-changed"]')).not.toBeNull();
  });

  it('shows the error of a failed merge', async () => {
    renderViewer(
      LAYOUT_URL,
      [
        { method: 'POST', match: /\/diff\/documents-layout$/, json: layoutDiff() },
        {
          method: 'POST',
          match: /\/merge\/documents-layout$/,
          respond: () => jsonResponse({ errorMessage: 'Layout is locked' }, 500),
        },
      ],
      <DocumentsPage />,
    );
    await layoutLoaded();
    rowTicker('requirement-layouter')!.click();
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(true));
    await confirmMerge();

    await openDialog('Merge error');
    expect(document.querySelector('.modal.error')).toHaveTextContent('Layout is locked');
  });

  it('shows "No differences" for equal layouts', async () => {
    const diff = layoutDiff();
    diff.pairedLayouts = diff.pairedLayouts.filter((pair) => pair.typeId === 'heading');
    renderLayout(diff);

    await vi.waitFor(() => expect(document.querySelector('.no-differences')).not.toBeNull(), { timeout: 5000 });
    expect(layoutTickers()).toHaveLength(0);
  });

  it('says so if neither document has a layout', async () => {
    const diff = layoutDiff();
    diff.pairedLayouts = [];
    renderLayout(diff);

    await vi.waitFor(() => expect(document.querySelector('.layout-none')).not.toBeNull(), { timeout: 5000 });
  });

  it('names the layouts of one document only in the unified view', async () => {
    renderLayout(layoutDiff(), fixture('documents-layout-merge.json'), `${LAYOUT_URL}&diffView=unified`);
    await layoutLoaded();

    expect(row('layout-task')!.querySelector('.only-in-source')).not.toBeNull();
    expect(row('layout-issue')!.querySelector('.only-in-target')).not.toBeNull();
    expect(row('layout-requirement')!.querySelector('[data-testid="unified-layout-type"]')).toHaveTextContent(
      'Requirement (requirement)',
    );
  });

  it('shows the error of a failed diff', async () => {
    renderViewer(
      LAYOUT_URL,
      [
        {
          method: 'POST',
          match: /\/diff\/documents-layout$/,
          respond: () => jsonResponse({ errorMessage: 'Document not found' }, 404),
        },
      ],
      <DocumentsPage />,
    );

    await vi.waitFor(
      () => expect(document.querySelector('[data-testid="app-alert-message"]')).toHaveTextContent('Document not found'),
      { timeout: 5000 },
    );
  });

  it('asks for the documents it is missing', async () => {
    renderLayout(layoutDiff(), {}, '/documents?sourceProjectId=elibrary&compareAs=Layout');

    await vi.waitFor(
      () =>
        expect(document.querySelector('[data-testid="app-alert-message"]')).toHaveTextContent(
          'Following parameters are missing',
        ),
      {
        timeout: 5000,
      },
    );
    expect(requestsTo(/\/diff\/documents-layout$/)).toHaveLength(0);
  });
});
