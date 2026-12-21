import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup } from 'vitest-browser-react';
import CollectionsPage from '../src/pages/CollectionsPage';
import DocumentsPage from '../src/pages/DocumentsPage';
import { setFieldValue } from './formextHelpers';
import { fixture, openControlPane, pairDiff, renderViewer, restoreUrl } from './viewerHarness';

// The "Fields configuration" dropdown of the configuration pane. It names the documents fields diff
// configuration, which lists the custom document fields the "Fields" mode compares. It is kept in the
// query string (fieldsConfig=...), and both the diff and the merge send it as configName.

const DOCUMENTS_URL =
  '/documents?sourceProjectId=elibrary&sourceSpaceId=Specification&sourceDocument=Catalog%20Specification' +
  '&targetProjectId=drivepilot&targetSpaceId=Design&targetDocument=Catalog%20Design&linkRole=relates_to&config=Default';

/** The names the viewer harness answers for any settings feature, from e2e/fixtures/configs.json. */
const FIELDS_CONFIGS = ['aTest', 'Default', 'E-Library'];

function renderDocuments(query: string) {
  renderViewer(
    `${DOCUMENTS_URL}${query}`,
    [
      { method: 'POST', match: /\/diff\/documents$/, json: fixture('documents-diff.json') ?? {} },
      { method: 'POST', match: /\/diff\/document-workitems$/, respond: pairDiff },
      { method: 'POST', match: /\/diff\/documents-fields$/, json: fixture('documents-fields.json') ?? {} },
    ],
    <DocumentsPage />,
  );
}

const urlOf = (input: RequestInfo | URL) => (typeof input === 'string' ? input : input.toString());

/** The bodies of the fields diff requests sent so far, oldest first. */
const fieldsDiffBodies = () =>
  vi
    .mocked(fetch)
    .mock.calls.filter(([input]) => /\/diff\/documents-fields$/.test(urlOf(input)))
    .map(([, init]) => JSON.parse(String(init?.body)) as Record<string, unknown>);

const fieldsConfigSelect = () => document.querySelector<HTMLSelectElement>('#fields-configuration');

const fieldsDiffShown = () =>
  vi.waitFor(() => expect(document.querySelector('[data-testid="version-field-diff"]')).not.toBeNull(), {
    timeout: 10000,
  });

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  restoreUrl();
});

describe('Fields configuration', () => {
  it('shows the default without writing it into the query string, and leaves it to the server', async () => {
    renderDocuments('&compareAs=Fields');
    await fieldsDiffShown();
    await openControlPane();

    await vi.waitFor(() => expect(fieldsConfigSelect()!.value).toBe('Default'));
    expect(document.querySelector('label[for="fields-configuration"]')!.textContent?.trim()).toBe(
      'Fields configuration:',
    );
    expect(document.querySelector('#configuration')).toBeNull();
    expect(new URLSearchParams(window.location.search).has('fieldsConfig')).toBe(false);
    // One diff only: nothing in the query string changed after the first one
    expect(fieldsDiffBodies()).toHaveLength(1);
    expect(fieldsDiffBodies()[0].configName).toBeNull();
  });

  it('offers the configurations of the source project and diffs again with the chosen one', async () => {
    renderDocuments('&compareAs=Fields&fieldsConfig=Default');
    await fieldsDiffShown();
    await openControlPane();

    await vi.waitFor(() =>
      expect(Array.from(fieldsConfigSelect()!.options).map((option) => option.value)).toEqual(FIELDS_CONFIGS),
    );
    expect(
      vi
        .mocked(fetch)
        .mock.calls.some(([input]) => urlOf(input).includes('/settings/fields-diff/names?scope=project/elibrary/')),
    ).toBe(true);

    setFieldValue(fieldsConfigSelect()!, 'aTest');

    await vi.waitFor(() => expect(new URLSearchParams(window.location.search).get('fieldsConfig')).toBe('aTest'));
    await vi.waitFor(() => expect(fieldsDiffBodies().at(-1)?.configName).toBe('aTest'));
  });

  it('replaces the work items configuration in the collections viewer', async () => {
    renderViewer(
      '/collections?sourceProjectId=elibrary&sourceCollectionId=1&targetProjectId=drivepilot&targetCollectionId=1' +
        '&linkRole=relates_to&config=Default&compareAs=Fields&sourceSpaceId=Specification' +
        '&sourceDocument=Administration+Specification&targetSpaceId=Specification' +
        '&targetDocument=Administration+Specification',
      [
        { method: 'POST', match: /\/diff\/collections$/, json: fixture('collection-merge.json') ?? {} },
        { method: 'POST', match: /\/diff\/documents-fields$/, json: fixture('documents-fields.json') ?? {} },
      ],
      <CollectionsPage />,
    );
    await fieldsDiffShown();
    await openControlPane();

    await vi.waitFor(() => expect(fieldsConfigSelect()).not.toBeNull());
    expect(document.querySelector('#configuration')).toBeNull();
    expect(document.querySelector('label[for="fields-configuration"]')!.textContent?.trim()).toBe(
      'Fields configuration:',
    );
  });

  it('is not offered when the documents are compared as work items', async () => {
    renderDocuments('&compareAs=Workitems');
    await vi.waitFor(() => expect(document.querySelector('.header .merge-pane')).not.toBeNull(), { timeout: 10000 });
    await openControlPane();

    expect(fieldsConfigSelect()).toBeNull();
    expect(document.querySelector('#configuration')).not.toBeNull();
    expect(document.querySelector('label[for="configuration"]')!.textContent?.trim()).toBe('WorkItems configuration:');
  });
});
