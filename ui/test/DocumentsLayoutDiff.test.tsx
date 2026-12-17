import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup } from 'vitest-browser-react';
import DocumentsPage from '../src/pages/DocumentsPage';
import { jsonResponse } from './mockFetch';
import { fixture, openDialog, renderViewer, restoreUrl } from './viewerHarness';

// The Layout mode of the documents viewer: the work item layouts of both documents, paired by type, with the
// fields of a layout matched by field. Only rows which differ can be selected, a moved field has two rows with one
// selection, and a layout of one document only is selected as a whole.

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
  it('pairs the layouts by type and matches their fields by field', async () => {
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
    // Each side numbers the fields of its own list
    expect(row('requirement-fieldsAtEnd/status')).toHaveTextContent('2. Status (status), Icon and Text');
    expect(row('requirement-fieldsAtEnd/status')).toHaveTextContent('3. Status (status)');
    expect(row('requirement-fieldsAtEnd/linkedWorkItems')).toHaveTextContent('roles: relates_to, depends_on');
    expect(row('requirement-sidebarWorkItemFields/assignee')).toHaveTextContent('1. Assignee (assignee)');
    // A moved field has a row where each document has it, and each row tells where the other one is
    expect(row('requirement-fieldsAtEnd/initialEstimate-source')).toHaveTextContent(
      '4. Initial Estimate (initialEstimate)',
    );
    expect(row('requirement-fieldsAtEnd/initialEstimate-source')).toHaveTextContent('moved to position 2');
    expect(row('requirement-fieldsAtEnd/initialEstimate-target')).toHaveTextContent('moved from position 4');
    expect(row('requirement-fieldsAtEnd/initialEstimate-target')).toHaveTextContent(
      '2. Initial Estimate (initialEstimate)',
    );
    expect(row('requirement-fieldsAtStart/priority-source')).toHaveTextContent('moved to position 4 in Fields at end');
    expect(row('requirement-fieldsAtStart/priority-target')).toHaveTextContent(
      'moved from position 2 in Fields at start',
    );
    expect(row('requirement-fieldsAtEnd')!.contains(row('requirement-fieldsAtStart/priority-target'))).toBe(true);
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

    // requirement: content, hidden, 8 field rows (two moved fields have two rows each); task and issue: their whole layout
    expect(layoutTickers()).toHaveLength(12);
    expect(rowTicker('requirement-layouter')).not.toBeNull();
    expect(rowTicker('requirement-fieldsAtEndAsTable')).toBeNull();
    expect(rowTicker('requirement-hidden')).not.toBeNull();
    expect(rowTicker('requirement-label')).toBeNull();
    expect(rowTicker('requirement-noPageBreak')).toBeNull();
    expect(rowTicker('requirement-fieldsAtStart/id')).toBeNull();
    expect(rowTicker('requirement-fieldsAtEnd/severity')).toBeNull();
    expect(rowTicker('requirement-fieldsAtEnd/dueDate')).not.toBeNull();
    expect(headerTicker('requirement')).toBeNull();
    expect(headerTicker('task')).not.toBeNull();
    expect(rowTicker('task-layouter')).toBeNull();
    expect(headerTicker('heading')).toBeNull();
  });

  it('selects both rows of a moved field with one checkbox', async () => {
    renderLayout();
    await layoutLoaded();

    rowTicker('requirement-fieldsAtEnd/initialEstimate-source')!.click();

    await vi.waitFor(() =>
      expect(document.querySelector('[data-testid="selection-count"]')).toHaveTextContent('1 selected'),
    );
    expect(rowTicker('requirement-fieldsAtEnd/initialEstimate-target')!.checked).toBe(true);
    expect(row('requirement-fieldsAtEnd/initialEstimate-source')).toHaveClass('selected');
    expect(row('requirement-fieldsAtEnd/initialEstimate-target')).toHaveClass('selected');

    rowTicker('requirement-fieldsAtEnd/initialEstimate-target')!.click();

    await vi.waitFor(() => expect(rowTicker('requirement-fieldsAtEnd/initialEstimate-source')!.checked).toBe(false));
  });

  it('merges the selected differences, grouped by type, along with the revisions they were found in', async () => {
    renderLayout();
    await layoutLoaded();

    rowTicker('requirement-layouter')!.click();
    rowTicker('requirement-fieldsAtEnd/linkedWorkItems')!.click();
    rowTicker('requirement-fieldsAtStart/priority-target')!.click();
    rowTicker('requirement-sidebarWorkItemFields/assignee')!.click();
    headerTicker('task')!.click();
    await vi.waitFor(() =>
      expect(document.querySelector('[data-testid="selection-count"]')).toHaveTextContent('5 selected'),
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
        fields: ['fieldsAtStart/priority', 'fieldsAtEnd/linkedWorkItems', 'sidebarWorkItemFields/assignee'],
      },
      {
        typeId: 'task',
        label: false,
        layouter: false,
        fieldsAtEndAsTable: false,
        hidden: false,
        noPageBreak: false,
        fields: [],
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
      expect(document.querySelector('[data-testid="selection-count"]')).toHaveTextContent('10 selected'),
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

  it('says so if the user may not change the target document', async () => {
    renderLayout(layoutDiff(), { success: false, targetModuleNotModifiable: true });
    await layoutLoaded();
    rowTicker('requirement-layouter')!.click();
    await vi.waitFor(() => expect(rowTicker('requirement-layouter')!.checked).toBe(true));

    await merge();

    expect(document.querySelector('[data-testid="merge-target-not-modifiable"]')).not.toBeNull();
    expect(document.querySelector('[data-testid="merge-completed-with-result"]')).toBeNull();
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
    // The unified view numbers the fields of the source, and a moved field still tells where the other document has it
    expect(row('requirement-fieldsAtEnd/initialEstimate-source')).toHaveTextContent(
      '4. Initial Estimate (initialEstimate) moved to position 2',
    );
    expect(row('requirement-fieldsAtEnd/dueDate')!.textContent!.trim()).toBe('Due Date (dueDate)');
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

  it('clears the error of a failed diff once another comparison loads', async () => {
    let requests = 0;
    renderViewer(
      LAYOUT_URL,
      [
        {
          method: 'POST',
          match: /\/diff\/documents-layout$/,
          respond: () =>
            ++requests === 1 ? jsonResponse({ errorMessage: 'Document not found' }, 404) : jsonResponse(layoutDiff()),
        },
      ],
      <DocumentsPage />,
    );
    await vi.waitFor(
      () => expect(document.querySelector('[data-testid="app-alert-message"]')).toHaveTextContent('Document not found'),
      { timeout: 5000 },
    );

    window.history.pushState({}, '', `${window.location.pathname}${window.location.search}&targetRevision=1`);
    window.dispatchEvent(new PopStateEvent('popstate'));

    await layoutLoaded();
    expect(requests).toBe(2);
    expect(document.querySelector('[data-testid="app-alert-message"]')).toBeNull();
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
