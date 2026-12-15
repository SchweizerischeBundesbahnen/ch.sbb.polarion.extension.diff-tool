import { expect } from '@playwright/test';
import { test } from './test-utils';

const LAYOUT_URL = '/documents?sourceProjectId=elibrary&sourceSpaceId=Specification&sourceDocument=Catalog%20Specification'
  + '&targetProjectId=drivepilot&targetSpaceId=Design&targetDocument=Catalog%20Design&config=Default&compareAs=Layout';

test.describe("diffing and merging of documents' layouts", () => {

  test.beforeEach(async ({ mockApi }) => {
    await mockApi.mockEndpoint({url: '**/extension/info', fixtureFile: 'version-info.json'});
    await mockApi.mockEndpoint({url: '**/communication/settings', fixtureFile: 'communication-settings.json'});
    await mockApi.mockEndpoint({url: '**/settings/diff/names?scope=project/elibrary/', fixtureFile: 'configs.json'});
    await mockApi.mockEndpoint({url: '**/diff/documents-layout', fixtureFile: 'documents-layout.json'});
    await mockApi.mockEndpoint({url: '**/merge/documents-layout', fixtureFile: 'documents-layout-merge.json'});
  });

  test('pairs the layouts by type and shows each difference on both sides', async ({ page }) => {
    await page.goto(LAYOUT_URL);
    await page.waitForSelector('.header .merge-pane', { state: 'visible' });

    await expect(page.locator('.app-title')).toContainText('Documents (Layout)');
    await expect(page.locator('.layout-diff')).toHaveCount(4);

    const requirement = page.getByTestId('layout-requirement');
    await expect(requirement.getByTestId('left-layout-type')).toHaveText('Requirement (requirement)');
    await expect(requirement.getByTestId('right-layout-type')).toHaveText('Requirement (requirement)');

    const content = page.getByTestId('requirement-layouter');
    await expect(content.locator('.left .diff-html-removed')).toHaveText('Description (paragraph)');
    await expect(content.locator('.right .diff-html-added')).toHaveText('Title and Description (section)');

    const status = page.getByTestId('requirement-fieldsAtEnd-1');
    await expect(status.locator('.left')).toContainText('2. Status (status), Icon and Text');
    await expect(status.locator('.right .diff-html-added')).toHaveText('Status (status)');

    // Equal rows are shown on both sides, without a checkbox
    const severity = page.getByTestId('requirement-fieldsAtEnd-0');
    await expect(severity.locator('.left')).toHaveText('1. Severity (severity)');
    await expect(severity.locator('.right')).toHaveText('1. Severity (severity)');
    await expect(severity.locator('input[type="checkbox"]')).toHaveCount(0);

    // A layout of the source document only is selected as a whole
    const task = page.getByTestId('layout-task');
    await expect(task.getByTestId('right-layout-type')).toHaveText('–');
    await expect(task.locator('input[type="checkbox"]')).toHaveCount(1);
  });

  test('merges the selected differences into the target document', async ({ page }) => {
    await page.goto(LAYOUT_URL);
    await page.waitForSelector('.header .merge-pane', { state: 'visible' });

    await page.getByLabel('Select Content of Requirement (requirement) for merge').check();
    await page.getByLabel('Select fields at end position 3 of Requirement (requirement) for merge').check();
    await page.getByLabel('Select the layout of Task (task) for creation in the target').check();
    await page.getByLabel('Select Hidden of Requirement (requirement) for merge').check();
    await expect(page.getByTestId('selection-count')).toHaveText('4 selected');

    await page.getByRole('button', { name: 'Merge into target' }).click();
    await expect(page.getByTestId('merge-confirmation')).toBeVisible();
    await expect(page.getByTestId('merge-confirmation-structural-changes-warning')).toHaveCount(0);

    const mergeRequest = page.waitForRequest('**/merge/documents-layout');
    await page.getByTestId('merge-confirmation-modal-action-button').click();
    const body = (await mergeRequest).postDataJSON();

    expect(body.mergeDirection).toBe(0);
    expect(body.leftDocument.moduleXmlRevision).toBe('1001');
    expect(body.rightDocument.moduleXmlRevision).toBe('2002');
    expect(body.layouts).toEqual([
      { typeId: 'requirement', label: false, layouter: true, fieldsAtEndAsTable: false, hidden: true, noPageBreak: false, fieldsAtStart: [], fieldsAtEnd: [2], sidebarFields: [] },
      { typeId: 'task', label: false, layouter: false, fieldsAtEndAsTable: false, hidden: false, noPageBreak: false, fieldsAtStart: [], fieldsAtEnd: [], sidebarFields: [] },
    ]);
    await expect(page.getByTestId('merge-completed-with-result')).toBeVisible();
  });

  test('shows both values of a difference on one line in the unified view', async ({ page }) => {
    await page.goto(`${LAYOUT_URL}&diffView=unified`);
    await page.waitForSelector('.header .merge-pane', { state: 'visible' });

    const content = page.getByTestId('requirement-layouter').locator('.unified');
    await expect(content.locator('.diff-html-removed')).toHaveText('Description (paragraph)');
    await expect(content.locator('.diff-html-added')).toHaveText('Title and Description (section)');
    await expect(page.getByTestId('layout-task').locator('.only-in-source')).toHaveText('Only in source');
    await expect(page.getByTestId('layout-issue').locator('.only-in-target')).toHaveText('Only in target');
  });

  test('offers Layout in "Compare"', async ({ page }) => {
    await page.goto(LAYOUT_URL);
    await page.waitForSelector('.header .merge-pane', { state: 'visible' });
    await page.locator('.control-pane .expand-button').click();

    await expect(page.locator('#target-type')).toHaveValue('Layout');
    // Work item options do not apply to layouts
    await expect(page.locator('#configuration')).toHaveCount(0);
    await expect(page.locator('#compare-enums-by-id')).toHaveCount(0);
  });
});
