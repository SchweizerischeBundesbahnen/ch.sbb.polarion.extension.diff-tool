import { Toaster } from '@sbb-polarion/react-sbb-polarion';
import { pageViolations } from '@sbb-polarion/react-sbb-polarion/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render } from 'vitest-browser-react';
import FieldsDiffConfigurationsPage from '../src/admin/pages/FieldsDiffConfigurationsPage';
import { answerConfirm } from './confirmDialog';
import { setFieldValue } from './formextHelpers';
import { type FetchMock, type Route, installFetchMock, jsonResponse } from './mockFetch';

// The whitelist of custom document fields the "Fields" comparison diffs: the project's document fields,
// the named-configuration pane, and save/cancel/default.

const origUrl = window.location.pathname + window.location.search;

const FIELDS = [
  { key: 'approver', name: 'Approver', documentTypes: ['Specification', 'Report'] },
  { key: 'scope', name: 'Scope', documentTypes: [] },
  { key: 'owner', name: 'Owner' },
];

const STORED = { diffFields: ['scope'], bundleTimestamp: '2026-12-18 10:00' };

function routes(overrides: Route[] = []): Route[] {
  return [
    ...overrides,
    { method: 'GET', match: /\/document-fields$/, json: FIELDS },
    {
      method: 'GET',
      match: /\/settings\/fields-diff\/names\?/,
      json: [{ name: 'Default', scope: 'project/elibrary/' }],
    },
    { method: 'GET', match: /\/names\/Default\/content/, json: STORED },
    { method: 'GET', match: /\/default-content$/, json: { diffFields: [] } },
    { method: 'GET', match: /\/revisions\?/, json: [{ name: '3388', date: '2026-06-30', author: 'jane' }] },
    { method: 'PUT', match: /\/names\/Default\/content/, json: {} },
  ];
}

function Page() {
  return (
    <>
      <FieldsDiffConfigurationsPage />
      <Toaster />
    </>
  );
}

async function renderPage(fetchMock: FetchMock = installFetchMock(routes())) {
  render(<Page />);
  await vi.waitFor(() => expect(document.querySelectorAll('#selected-fields option').length).toBeGreaterThan(0));
  return fetchMock;
}

const optionsOf = (id: string) =>
  Array.from(document.querySelectorAll<HTMLOptionElement>(`#${id} option`)).map((option) => option.textContent);

const toolbarButton = (index: number) =>
  Array.from(document.querySelectorAll<HTMLButtonElement>('.actions-pane button'))[index];

function addField(label: string) {
  const available = document.querySelector<HTMLSelectElement>('#available-fields')!;
  Array.from(available.options).forEach((option) => {
    option.selected = option.textContent === label;
  });
  available.dispatchEvent(new Event('change', { bubbles: true }));
  document.querySelector<HTMLButtonElement>('#add-button')!.click();
}

const putBody = (fetchMock: FetchMock) => {
  const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT');
  return put ? { url: String(put[0]), body: JSON.parse(String(put[1]!.body)) } : undefined;
};

beforeEach(() => {
  window.history.replaceState({}, '', '?feature=fields-diff-configurations&embedded=true&scope=project/elibrary/');
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  window.history.replaceState({}, '', origUrl);
  document.cookie = 'selected-configuration-fields-diff=; path=/; max-age=0';
});

describe('FieldsDiffConfigurationsPage', () => {
  it('loads the document fields of the scope project and shows the stored selection', async () => {
    const fetchMock = await renderPage();

    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('/projects/elibrary/document-fields'))).toBe(true);
    expect(optionsOf('selected-fields')).toEqual(['Scope [scope]']);
    expect(optionsOf('available-fields')).toEqual(['Approver [approver - Specification, Report]', 'Owner [owner]']);
  });

  it('saves the selected field IDs under the selected configuration', async () => {
    const fetchMock = await renderPage();

    addField('Approver [approver - Specification, Report]');
    await vi.waitFor(() => expect(optionsOf('selected-fields')).toHaveLength(2));
    toolbarButton(0).click();

    await vi.waitFor(() => {
      const put = putBody(fetchMock);
      expect(put).toBeDefined();
      expect(put!.url).toContain('/settings/fields-diff/names/Default/content?scope=project%2Felibrary%2F');
      expect(put!.body).toEqual({ diffFields: ['scope', 'approver'] });
    });
    await vi.waitFor(() => expect(document.body.textContent).toContain('Settings saved'));
  });

  it('reports a failed save', async () => {
    await renderPage(
      installFetchMock(
        routes([
          {
            method: 'PUT',
            match: /\/names\/Default\/content/,
            respond: () => jsonResponse({ message: 'no write access' }, 403),
          },
        ]),
      ),
    );

    toolbarButton(0).click();

    await vi.waitFor(() => expect(document.body.textContent).toContain('Settings not saved: no write access'));
  });

  it('fills the form with the empty default only after confirmation, and saves nothing', async () => {
    const fetchMock = await renderPage();

    toolbarButton(2).click();
    await answerConfirm('OK');

    await vi.waitFor(() => expect(optionsOf('selected-fields')).toEqual([]));
    expect(putBody(fetchMock)).toBeUndefined();
  });

  it('re-reads the configuration on Cancel after confirmation', async () => {
    const fetchMock = await renderPage();
    addField('Owner [owner]');
    await vi.waitFor(() => expect(optionsOf('selected-fields')).toHaveLength(2));

    toolbarButton(1).click();
    await answerConfirm('OK');

    await vi.waitFor(() => expect(optionsOf('selected-fields')).toEqual(['Scope [scope]']));
    expect(putBody(fetchMock)).toBeUndefined();
  });

  it('drops a Cancel reload which arrives after another configuration was selected', async () => {
    const fetchMock = installFetchMock(
      routes([
        {
          method: 'GET',
          match: /\/settings\/fields-diff\/names\?/,
          json: [
            { name: 'Default', scope: 'project/elibrary/' },
            { name: 'Specs', scope: 'project/elibrary/' },
          ],
        },
        { method: 'GET', match: /\/names\/Specs\/content/, json: { diffFields: ['approver'] } },
      ]),
    );
    // Holds back the next load of Default, the one Cancel makes, until the test releases it
    const respond = fetchMock.getMockImplementation()!;
    let holdNextDefaultLoad = false;
    let releaseDefaultLoad = () => {};
    fetchMock.mockImplementation(async (input, init) => {
      if (holdNextDefaultLoad && /\/names\/Default\/content/.test(String(input)) && init?.method !== 'PUT') {
        holdNextDefaultLoad = false;
        await new Promise<void>((resolve) => {
          releaseDefaultLoad = resolve;
        });
      }
      return respond(input, init);
    });
    await renderPage(fetchMock);

    holdNextDefaultLoad = true;
    toolbarButton(1).click();
    await answerConfirm('OK');
    await vi.waitFor(() => expect(holdNextDefaultLoad).toBe(false));

    const configurationSelect = Array.from(document.querySelectorAll('select')).find((select) =>
      Array.from(select.options).some((option) => option.value === 'Specs'),
    )!;
    setFieldValue(configurationSelect, 'Specs');
    const specsFields = ['Approver [approver - Specification, Report]'];
    await vi.waitFor(() => expect(optionsOf('selected-fields')).toEqual(specsFields));

    releaseDefaultLoad();
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(optionsOf('selected-fields')).toEqual(specsFields);

    toolbarButton(0).click();
    await vi.waitFor(() => {
      const put = putBody(fetchMock);
      expect(put!.url).toContain('/settings/fields-diff/names/Specs/content');
      expect(put!.body).toEqual({ diffFields: ['approver'] });
    });
  });

  it('surfaces a failure while re-reading on Cancel', async () => {
    await renderPage();
    // Re-point content reads at a failure only now, so the initial load succeeded.
    installFetchMock(
      routes([
        {
          method: 'GET',
          match: /\/names\/Default\/content/,
          respond: () => jsonResponse({ errorMessage: 'vanished' }, 404),
        },
      ]),
    );

    toolbarButton(1).click();
    await answerConfirm('OK');

    await vi.waitFor(() => expect(document.querySelector('.alert-error')!.textContent).toContain('vanished'));
  });

  it('reports a failure while loading the default values', async () => {
    const fetchMock = installFetchMock(
      routes([
        {
          method: 'GET',
          match: /\/default-content$/,
          respond: () => jsonResponse({ errorMessage: 'no defaults' }, 500),
        },
      ]),
    );
    await renderPage(fetchMock);

    toolbarButton(2).click();
    await answerConfirm('OK');

    await vi.waitFor(() => expect(document.body.textContent).toContain('no defaults'));
  });

  it('reports a failure while loading a revision', async () => {
    const fetchMock = installFetchMock(
      routes([{ method: 'GET', match: /revision=3388/, respond: () => jsonResponse({ errorMessage: 'gone' }, 404) }]),
    );
    await renderPage(fetchMock);
    toolbarButton(3).click();
    await vi.waitFor(() => expect(document.querySelector('.revert-to-revision-button')).not.toBeNull());

    document.querySelector<HTMLButtonElement>('.revert-to-revision-button')!.click();

    await vi.waitFor(() => expect(document.body.textContent).toContain('gone'));
  });

  it('toggles the revisions table', async () => {
    await renderPage();

    toolbarButton(3).click();
    await vi.waitFor(() => expect(document.body.textContent).toContain('3 388'));
  });

  it('loads a revision into the form when its revert arrow is pressed, without persisting it', async () => {
    const fetchMock = await renderPage();
    toolbarButton(3).click();
    await vi.waitFor(() => expect(document.querySelector('.revert-to-revision-button')).not.toBeNull());

    document.querySelector<HTMLButtonElement>('.revert-to-revision-button')!.click();

    await vi.waitFor(() => expect(document.body.textContent).toContain('Loaded revision 3388'));
    expect(putBody(fetchMock)).toBeUndefined();
  });

  it('shows an error when the document fields cannot be loaded', async () => {
    installFetchMock(routes([{ method: 'GET', match: /\/document-fields$/, respond: () => jsonResponse({}, 500) }]));
    render(<Page />);

    await vi.waitFor(() =>
      expect(document.querySelector('.alert-error')!.textContent).toContain('Loading document fields failed'),
    );
  });

  it('asks for a project scope', async () => {
    window.history.replaceState({}, '', '?feature=fields-diff-configurations&embedded=true&scope=');
    installFetchMock(routes());
    render(<Page />);

    await vi.waitFor(() =>
      expect(document.querySelector('.alert-error')!.textContent).toContain('must be opened in a project scope'),
    );
  });

  it('has no WCAG A/AA violations', async () => {
    await renderPage();
    expect(await pageViolations()).toEqual([]);
  });
});
