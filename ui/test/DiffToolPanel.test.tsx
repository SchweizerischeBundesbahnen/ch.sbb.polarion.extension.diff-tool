import { a11yViolations } from '@sbb-polarion/react-sbb-polarion/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { mountDiffToolPanel } from '../src/formext/mountDiffToolPanel';
import { readPanelProps } from '../src/formext/panelProps';
import {
  $,
  PANEL_PROPS,
  clickCheckbox,
  forgetRememberedSelections,
  mountPanel,
  selectOption,
  waitForPanel,
} from './formextHelpers';
import { type FetchMock, type Route, installFetchMock, jsonResponse } from './mockFetch';

// Behaviour of the port of DiffTool.js + the diff-tool.html fragment. Mounted exactly as Polarion mounts
// it - into a shadow root on a div carrying `data-props` - so these also cover the entry point, the props
// parsing and the shadow-root arrangement.

const SPACES = [
  { id: 'design', name: 'design', title: 'Design' },
  { id: 'specification', name: 'specification', title: 'specification' },
  { id: '_default', name: 'Default Space', title: 'Default Space' },
];
const DOCUMENTS = [
  { id: 'Design Spec', title: 'Design Specification' },
  { id: 'Test Plan', title: 'Test Plan' },
];
const OTHER_SPACE = { id: 'other', name: 'other', title: 'Other' };
const REVISIONS = [
  { name: '300', baselineName: 'Release 2' },
  { name: '200', baselineName: null },
  { name: '100', baselineName: 'Release 1' },
];

function routes(overrides: Route[] = []): Route[] {
  return [
    ...overrides,
    { method: 'GET', match: /\/projects\/[^/]+\/spaces$/, json: SPACES },
    { method: 'GET', match: /\/spaces\/[^/]+\/documents$/, json: DOCUMENTS },
    { method: 'GET', match: /\/documents\/[^/]+\/revisions$/, json: REVISIONS },
  ];
}

let panel: ReturnType<typeof mountPanel> | null = null;

async function open(fetchMock: FetchMock = installFetchMock(routes())) {
  panel = mountPanel(mountDiffToolPanel, 'diff-tool-panel');
  await waitForPanel(panel, 'compare-documents');
  return { shadow: panel.shadow, fetchMock: fetchMock };
}

/** Unmounts and mounts again, as Polarion does when the next document's properties are opened. */
async function reopen(fetchMock: FetchMock = installFetchMock(routes())) {
  panel!.unmount();
  panel = mountPanel(mountDiffToolPanel, 'diff-tool-panel');
  await waitForPanel(panel, 'compare-documents');
  return { shadow: panel.shadow, fetchMock: fetchMock };
}

/** Walks the target selection down to a document in another project. */
async function pickTargetDocument(shadow: ShadowRoot) {
  await selectOption(shadow, 'comparison-project-selector', 'drivepilot');
  await selectOption(shadow, 'comparison-space-selector', 'design');
  await selectOption(shadow, 'document-selector', 'Design Spec');
}

const compareButton = (shadow: ShadowRoot) => $<HTMLButtonElement>(shadow, '#compare-documents');

afterEach(() => {
  panel?.unmount();
  panel = null;
  forgetRememberedSelections();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  localStorage.clear();
});

describe('readPanelProps', () => {
  it('reads the JSON the server escaped into the attribute', () => {
    const host = document.createElement('div');
    host.dataset.props = JSON.stringify({ sourceProjectId: 'elibrary', projects: [{ id: 'a', name: 'A' }] });

    const props = readPanelProps(host);

    expect(props.sourceProjectId).toBe('elibrary');
    expect(props.projects).toEqual([{ id: 'a', name: 'A' }]);
    // Absent keys fall back to empty rather than undefined, so the panel never maps over undefined.
    expect(props.configurations).toEqual([]);
    expect(props.fieldsConfigurations).toEqual([]);
  });

  it('degrades to empty props rather than throwing when the attribute is missing or malformed', () => {
    const missing = document.createElement('div');
    expect(readPanelProps(missing).projects).toEqual([]);

    const malformed = document.createElement('div');
    malformed.dataset.props = '{not json';
    vi.spyOn(console, 'error').mockImplementation(() => {});
    expect(readPanelProps(malformed).projects).toEqual([]);
  });
});

describe('mountDiffToolPanel', () => {
  it('reports a missing mount target instead of throwing', () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});

    expect(mountDiffToolPanel('#nowhere')).toBeUndefined();
    expect(error).toHaveBeenCalled();
  });

  it('renders into a shadow root, keeping the panel out of the shared page', async () => {
    const { shadow } = await open();

    expect(shadow.mode).toBe('open');
    // The container carries the token scope plus the classes the panel CSS is written against.
    expect(shadow.querySelector('.comparison.form-wrapper.sbb-ui')).not.toBeNull();
    // Nothing leaked into the light DOM: the ids only resolve through the shadow root.
    expect(document.querySelector('#compare-documents')).toBeNull();
  });

  it('un-clips the Polarion cell that would otherwise cut off the dropdown popups', async () => {
    const cell = document.createElement('td');
    const clipped = document.createElement('div');
    clipped.style.overflow = 'hidden';
    cell.appendChild(clipped);
    document.body.appendChild(cell);
    const host = document.createElement('div');
    host.id = 'diff-tool-panel';
    host.dataset.props = JSON.stringify(PANEL_PROPS);
    clipped.appendChild(host);

    const root = mountDiffToolPanel('#diff-tool-panel')!;

    expect(clipped.style.overflow).toBe('visible');
    root.unmount();
    cell.remove();
  });
});

describe('DiffToolPanel', () => {
  it('offers the projects the server injected', async () => {
    const { shadow } = await open();

    const options = Array.from($<HTMLSelectElement>(shadow, '#comparison-project-selector').options).map(
      (option) => option.textContent,
    );
    expect(options).toEqual(expect.arrayContaining(['E-Library', 'Drive Pilot']));
  });

  it('preselects the first configuration the server sent', async () => {
    const { shadow } = await open();

    expect($<HTMLSelectElement>(shadow, '#comparison-config-selector').value).toBe('Default');
    expect($<HTMLSelectElement>(shadow, '#comparison-fields-config-selector').value).toBe('Default');
  });

  it('shows each space by its title, with its ID as the hint', async () => {
    const { shadow } = await open();

    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    await vi.waitFor(() =>
      expect(
        Array.from($<HTMLSelectElement>(shadow, '#comparison-space-selector').options)
          .filter((option) => option.value)
          .map((option) => [option.textContent, option.dataset.hint]),
      ).toEqual([
        ['Design', 'design'],
        ['specification', undefined],
        ['Default Space', undefined],
      ]),
    );
  });

  it('loads the spaces of the chosen project, then the documents of the chosen space', async () => {
    const { shadow, fetchMock } = await open();

    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    await vi.waitFor(() =>
      expect(fetchMock.mock.calls.some(([url]) => String(url).endsWith('/projects/drivepilot/spaces'))).toBe(true),
    );
    await selectOption(shadow, 'comparison-space-selector', 'design');
    await vi.waitFor(() =>
      expect(
        fetchMock.mock.calls.some(([url]) => String(url).endsWith('/projects/drivepilot/spaces/design/documents')),
      ).toBe(true),
    );
    await vi.waitFor(() =>
      expect(
        Array.from($<HTMLSelectElement>(shadow, '#document-selector').options).map((option) => option.textContent),
      ).toEqual(expect.arrayContaining(['Design Specification', 'Test Plan'])),
    );
  });

  it('clears the space and document when the new project does not offer them', async () => {
    const { shadow } = await open(
      installFetchMock(routes([{ method: 'GET', match: /\/projects\/elibrary\/spaces$/, json: [OTHER_SPACE] }])),
    );
    await pickTargetDocument(shadow);

    await selectOption(shadow, 'comparison-project-selector', 'elibrary');

    await vi.waitFor(() => expect($<HTMLSelectElement>(shadow, '#comparison-space-selector').value).toBe(''));
    expect($<HTMLSelectElement>(shadow, '#document-selector').value).toBe('');
  });

  it('keeps Compare disabled until a target document is chosen', async () => {
    const { shadow } = await open();
    expect(compareButton(shadow).disabled).toBe(true);

    await pickTargetDocument(shadow);

    await vi.waitFor(() => expect(compareButton(shadow).disabled).toBe(false));
  });

  it('opens the comparison with everything the viewer needs', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    await vi.waitFor(() => expect(compareButton(shadow).disabled).toBe(false));
    await selectOption(shadow, 'comparison-link-role-selector', 'relates_to');
    await selectOption(shadow, 'comparison-config-selector', 'Strict');
    await selectOption(shadow, 'comparison-fields-config-selector', 'Specs');

    compareButton(shadow).click();

    const url = String(openSpy.mock.calls[0][0]);
    const query = new URLSearchParams(url.split('?')[1]);
    expect(query.get('sourceProjectId')).toBe('elibrary');
    expect(query.get('sourceSpaceId')).toBe('specification');
    expect(query.get('sourceDocument')).toBe('Product Specification');
    expect(query.get('targetProjectId')).toBe('drivepilot');
    expect(query.get('targetSpaceId')).toBe('design');
    expect(query.get('targetDocument')).toBe('Design Spec');
    expect(query.get('linkRole')).toBe('relates_to');
    expect(query.get('config')).toBe('Strict');
    expect(query.get('fieldsConfig')).toBe('Specs');
    expect(query.get('branched')).toBe('false');
  });

  it('compares the source document against itself when asked to', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();

    clickCheckbox(shadow, 'compare-with-same-checkbox');

    // The whole target selection is hidden and Compare is immediately available. The project / space /
    // document group goes as a section, so the hairline above it goes with it rather than being left
    // over an empty group.
    await vi.waitFor(() => expect(compareButton(shadow).disabled).toBe(false));
    expect($<HTMLElement>(shadow, '#comparison-target-wrapper').className).toContain('hide');
    expect($<HTMLElement>(shadow, '#comparison-link-role-wrapper').className).toContain('hide');
    expect($<HTMLElement>(shadow, '#compare-as-branched-wrapper').className).toContain('hide');

    compareButton(shadow).click();

    const query = new URLSearchParams(String(openSpy.mock.calls[0][0]).split('?')[1]);
    expect(query.get('targetProjectId')).toBe('elibrary');
    expect(query.get('targetSpaceId')).toBe('specification');
    expect(query.get('targetDocument')).toBe('Product Specification');
  });

  it('drops the link role when comparing branched documents, which pair through their own role', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    await selectOption(shadow, 'comparison-link-role-selector', 'relates_to');

    clickCheckbox(shadow, 'compare-as-branched-checkbox');

    await vi.waitFor(() => expect($<HTMLElement>(shadow, '#comparison-link-role-wrapper').className).toContain('hide'));
    compareButton(shadow).click();

    const url = String(openSpy.mock.calls[0][0]);
    expect(url).toContain('&branched=true');
    expect(url).not.toContain('linkRole');
  });

  it('lists the revisions of the target document, newest first behind HEAD', async () => {
    const { shadow } = await open();
    await pickTargetDocument(shadow);

    clickCheckbox(shadow, 'revision-select-from-list');

    await vi.waitFor(() => expect(shadow.querySelector('#revision-selector')).not.toBeNull());
    await vi.waitFor(() =>
      expect(
        Array.from($<HTMLSelectElement>(shadow, '#revision-selector').options).map((option) => option.textContent),
      ).toEqual(['HEAD', '300 | Release 2', '200', '100 | Release 1']),
    );
    // HEAD is preselected, which is what the empty targetRevision means to the viewer.
    expect($<HTMLSelectElement>(shadow, '#revision-selector').value).toBe('');
  });

  it('narrows the revision list to baselines and reselects the newest one still shown', async () => {
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    clickCheckbox(shadow, 'revision-select-from-list');
    await vi.waitFor(() => expect($<HTMLSelectElement>(shadow, '#revision-selector').options.length).toBe(4));

    clickCheckbox(shadow, 'baseline-checkbox');

    await vi.waitFor(() =>
      expect(
        Array.from($<HTMLSelectElement>(shadow, '#revision-selector').options).map((option) => option.textContent),
      ).toEqual(['300 | Release 2', '100 | Release 1']),
    );
    expect($<HTMLSelectElement>(shadow, '#revision-selector').value).toBe('300');
  });

  // The row's label used to carry `htmlFor="revision-enter-manually"`, so clicking `Revision:` chose
  // "Enter manually" and the revision picked from the list was dropped from the comparison URL.
  it('keeps the picked revision when the Revision: label is clicked', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    clickCheckbox(shadow, 'revision-select-from-list');
    await selectOption(shadow, 'revision-selector', '200');

    $<HTMLLabelElement>(shadow, '#revision-label').click();

    // Still in list mode, with the revision the user chose.
    expect($<HTMLInputElement>(shadow, '#revision-select-from-list').checked).toBe(true);
    expect($<HTMLSelectElement>(shadow, '#revision-selector').value).toBe('200');
    compareButton(shadow).click();
    expect(String(openSpy.mock.calls[0][0])).toContain('&targetRevision=200');
  });

  // A radio group cannot be named by a `<label>` of its own, so each points at the visible text that
  // says what its options decide - the row's label, or the switch that revealed it. Without a name the
  // `role="radiogroup"` leaves a screen reader reading the options and not the question.
  it('names every radio group with the visible text above it', async () => {
    const { shadow } = await open();
    clickCheckbox(shadow, 'use-work-items-filter');
    await vi.waitFor(() => expect(shadow.querySelectorAll('[role="radiogroup"]').length).toBe(2));

    const named = Array.from(shadow.querySelectorAll<HTMLElement>('[role="radiogroup"]')).map((group) => {
      const labelId = group.getAttribute('aria-labelledby');
      // Resolvable, not merely present: an aria-labelledby pointing at nothing names nothing.
      return $<HTMLElement>(shadow, `#${labelId}`).textContent;
    });

    expect(named).toEqual(['Revision:', 'Use work items filter']);
  });

  it('sends the revision picked from the list', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    clickCheckbox(shadow, 'revision-select-from-list');
    await selectOption(shadow, 'revision-selector', '200');

    compareButton(shadow).click();

    expect(String(openSpy.mock.calls[0][0])).toContain('&targetRevision=200');
  });

  it('sends a manually entered revision, and steps it with the spinner carets', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);

    // Stepping up from an empty field reaches 1, as the native spinner did.
    const [up, down] = Array.from(shadow.querySelectorAll<HTMLButtonElement>('.sbb-number-spin button'));
    up.click();
    up.click();
    down.click();

    await vi.waitFor(() => expect($<HTMLInputElement>(shadow, '#select-revision-manual-input').value).toBe('1'));
    compareButton(shadow).click();
    expect(String(openSpy.mock.calls[0][0])).toContain('&targetRevision=1');
  });

  it('passes the work items filter through to the viewer', async () => {
    const openSpy = vi.spyOn(window, 'open').mockReturnValue(null);
    const { shadow } = await open();
    await pickTargetDocument(shadow);

    clickCheckbox(shadow, 'use-work-items-filter');
    await vi.waitFor(() => expect(shadow.querySelector('#work-items-filter-input')).not.toBeNull());
    const input = $<HTMLInputElement>(shadow, '#work-items-filter-input');
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, 'EL-1 EL-2');
    input.dispatchEvent(new Event('input', { bubbles: true }));
    clickCheckbox(shadow, 'include-work-items');

    compareButton(shadow).click();

    const hash = new URLSearchParams(String(openSpy.mock.calls[0][0]).split('?')[1]).get('additionalParams')!;
    expect(JSON.parse(localStorage.getItem(`${hash}_additionalParams`)!).filter).toEqual({
      value: 'EL-1 EL-2',
      type: 'include',
    });
  });

  it('shows the alert when a list cannot be loaded', async () => {
    const { shadow } = await open(
      installFetchMock(
        routes([{ method: 'GET', match: /\/spaces$/, respond: () => jsonResponse({ message: 'boom' }, 500) }]),
      ),
    );

    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    await vi.waitFor(() =>
      expect(shadow.querySelector('.notifications .alert-error')?.textContent).toBe('Error occurred loading spaces'),
    );
  });

  it('blocks the panel with a progress overlay while a list is loading', async () => {
    let release: (value: Response) => void = () => {};
    const { shadow } = await open(
      installFetchMock(routes([{ method: 'GET', match: /\/spaces$/, respond: () => jsonResponse(SPACES) }])),
    );
    // Re-mock so the spaces request hangs until this test lets it finish.
    vi.stubGlobal(
      'fetch',
      vi.fn(() => new Promise<Response>((resolve) => (release = resolve))),
    );

    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    await vi.waitFor(() => expect(shadow.querySelector('.in-progress-overlay.show')).not.toBeNull());
    expect(shadow.querySelector('#comparison-in-progress-message')?.textContent).toBe('Loading spaces');

    release(jsonResponse(SPACES));
    await vi.waitFor(() => expect(shadow.querySelector('.in-progress-overlay.show')).toBeNull());
  });
});

// The legacy panels remembered every dropdown choice in a cookie (the generic SearchableDropdown's
// _saveSelection) and restored it while building the view, so comparing many documents against the same
// target project and configuration meant picking them once. See src/formext/rememberedSelection.ts.
describe('remembered selections', () => {
  it('brings the whole target selection back when the panel is opened again', async () => {
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    await selectOption(shadow, 'comparison-link-role-selector', 'relates_to');
    await selectOption(shadow, 'comparison-config-selector', 'Strict');
    await selectOption(shadow, 'comparison-fields-config-selector', 'Specs');

    const { shadow: reopened } = await reopen();

    // Project, link role and configuration are restored at mount; the space and document only once
    // their lists have loaded, which is the cascade the legacy refresh() calls drove.
    await vi.waitFor(() =>
      expect($<HTMLSelectElement>(reopened, '#comparison-project-selector').value).toBe('drivepilot'),
    );
    await vi.waitFor(() => expect($<HTMLSelectElement>(reopened, '#comparison-space-selector').value).toBe('design'));
    await vi.waitFor(() => expect($<HTMLSelectElement>(reopened, '#document-selector').value).toBe('Design Spec'));
    expect($<HTMLSelectElement>(reopened, '#comparison-link-role-selector').value).toBe('relates_to');
    expect($<HTMLSelectElement>(reopened, '#comparison-config-selector').value).toBe('Strict');
    expect($<HTMLSelectElement>(reopened, '#comparison-fields-config-selector').value).toBe('Specs');
  });

  it('stores the choice under the cookie name the legacy dropdown used', async () => {
    const { shadow } = await open();

    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    // Same name, so a choice remembered before this port is still found afterwards.
    expect(document.cookie).toContain('searchable_dropdown_comparison-project-selector=drivepilot');
  });

  it('ignores a remembered value that is no longer offered', async () => {
    document.cookie = 'searchable_dropdown_comparison-project-selector=deleted_project; path=/';
    document.cookie = 'searchable_dropdown_comparison-config-selector=Removed; path=/';

    const { shadow } = await open();

    expect($<HTMLSelectElement>(shadow, '#comparison-project-selector').value).toBe('');
    // Falls back to the configuration the server marks selected rather than to nothing.
    expect($<HTMLSelectElement>(shadow, '#comparison-config-selector').value).toBe('Default');
  });

  it('forgets a dropdown the user cleared', async () => {
    const { shadow } = await open();
    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');

    await selectOption(shadow, 'comparison-project-selector', '');

    const { shadow: reopened } = await reopen();
    expect($<HTMLSelectElement>(reopened, '#comparison-project-selector').value).toBe('');
  });

  it('restores the revision picked from the list once the revisions load', async () => {
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    clickCheckbox(shadow, 'revision-select-from-list');
    await selectOption(shadow, 'revision-selector', '200');

    const { shadow: reopened } = await reopen();
    clickCheckbox(reopened, 'revision-select-from-list');

    // Wins over "the first visible one", which is the order the legacy baselineSelected() + refresh() had.
    await vi.waitFor(() => expect($<HTMLSelectElement>(reopened, '#revision-selector').value).toBe('200'));
  });
});

// A panel lives in a shadow root that its mount already gives `.sbb-ui`, so it is scanned through its host.
describe('DiffToolPanel, accessibility', () => {
  it('has no WCAG A/AA violations as opened', async () => {
    await open();
    expect(await a11yViolations(panel!.host)).toEqual([]);
  });

  it('has no WCAG A/AA violations with a target document chosen', async () => {
    const { shadow } = await open();
    await pickTargetDocument(shadow);
    expect(await a11yViolations(panel!.host)).toEqual([]);
  });

  it('has no WCAG A/AA violations with the work items filter on', async () => {
    const { shadow } = await open();
    clickCheckbox(shadow, 'use-work-items-filter');
    await vi.waitFor(() => expect(shadow.querySelector('#work-items-filter-input')).not.toBeNull());
    expect(await a11yViolations(panel!.host)).toEqual([]);
    // Axe accepts the placeholder as a name, so the scan alone would not notice the aria-label going.
    expect($<HTMLInputElement>(shadow, '#work-items-filter-input')).toHaveAttribute('aria-label', 'Work item IDs');
  });

  it('has no WCAG A/AA violations with the alert of a list that could not be loaded', async () => {
    const { shadow } = await open(
      installFetchMock(
        routes([{ method: 'GET', match: /\/spaces$/, respond: () => jsonResponse({ message: 'boom' }, 500) }]),
      ),
    );
    await selectOption(shadow, 'comparison-project-selector', 'drivepilot');
    await vi.waitFor(() => expect(shadow.querySelector('.notifications .alert-error')).not.toBeNull());
    expect(await a11yViolations(panel!.host)).toEqual([]);
  });
});
