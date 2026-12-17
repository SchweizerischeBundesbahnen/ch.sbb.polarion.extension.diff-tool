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

    // Fields are matched by field, and each side numbers the fields of its own list
    const status = page.getByTestId('requirement-fieldsAtEnd/status');
    await expect(status.locator('.left')).toContainText('2. Status (status), Icon and Text');
    await expect(status.locator('.right')).toContainText('3. Status (status)');
    await expect(status.locator('.right .diff-html-added')).toHaveText('Status (status)');

    // A moved field has a row where each document has it, each with the place of the other one
    await expect(page.getByTestId('requirement-fieldsAtEnd/initialEstimate-source').locator('.right')).toHaveText('moved to position 2');
    await expect(page.getByTestId('requirement-fieldsAtEnd/initialEstimate-target').locator('.left')).toHaveText('moved from position 4');
    await expect(page.getByTestId('requirement-fieldsAtStart/priority-source').locator('.right')).toHaveText('moved to position 4 in Fields at end');

    // Equal rows are shown on both sides, without a checkbox
    const severity = page.getByTestId('requirement-fieldsAtEnd/severity');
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
    await page.getByLabel('Select Linked Work Items in fields at end of Requirement (requirement) for merge').check();
    // Either row of a moved field selects its move
    await page.getByLabel('Select the move of Initial Estimate in fields at end of Requirement (requirement) for merge, at its target position').check();
    await expect(page.getByLabel('Select the move of Initial Estimate in fields at end of Requirement (requirement) for merge, at its source position')).toBeChecked();
    await page.getByLabel('Select the layout of Task (task) for creation in the target').check();
    await page.getByLabel('Select Hidden of Requirement (requirement) for merge').check();
    await expect(page.getByTestId('selection-count')).toHaveText('5 selected');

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
      { typeId: 'requirement', label: false, layouter: true, fieldsAtEndAsTable: false, hidden: true, noPageBreak: false, fields: ['fieldsAtEnd/initialEstimate', 'fieldsAtEnd/linkedWorkItems'] },
      { typeId: 'task', label: false, layouter: false, fieldsAtEndAsTable: false, hidden: false, noPageBreak: false, fields: [] },
    ]);
    await expect(page.getByTestId('merge-completed-with-result')).toBeVisible();
  });

  test('says so if the user may not change the target document', async ({ page, mockApi }) => {
    await mockApi.mockEndpoint({url: '**/merge/documents-layout', fixtureFile: 'documents-layout-merge-not-modifiable.json'});
    await page.goto(LAYOUT_URL);
    await page.waitForSelector('.header .merge-pane', { state: 'visible' });

    await page.getByLabel('Select Content of Requirement (requirement) for merge').check();
    await page.getByRole('button', { name: 'Merge into target' }).click();
    await page.getByTestId('merge-confirmation-modal-action-button').click();

    await expect(page.getByTestId('merge-target-not-modifiable')).toHaveText('Your permissions in Polarion do not allow you to change the target document.');
    await expect(page.getByTestId('merge-completed-with-result')).toHaveCount(0);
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
