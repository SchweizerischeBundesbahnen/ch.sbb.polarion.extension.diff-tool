import { test, pickOption } from "./test-utils";
import { expect } from "@playwright/test";
import fs from "fs";
import { fileURLToPath } from "url";

const fixturesDir = fileURLToPath(new URL("./fixtures/", import.meta.url));


test.describe("page of diffing Collections c", () => {

  test.beforeEach(async ({page, mockApi}) => {
    await mockApi.mockEndpoint({url: '**/extension/info', fixtureFile: 'version-info.json'});
    await mockApi.mockEndpoint({url: '**/communication/settings', fixtureFile: 'communication-settings.json'});
    await mockApi.mockEndpoint({url: '**/settings/diff/names?scope=project/elibrary/', fixtureFile: 'configs.json'});
    // CollectionsDiff loads the *target* project's configuration names too; unmocked it 404s and the
    // component's catch opens a native alert, which Playwright then auto-dismisses mid-test.
    await mockApi.mockEndpoint({url: '**/settings/diff/names?scope=project/Project2/', fixtureFile: 'configs.json'});
    await mockApi.mockEndpoint({url: '**/diff/collections', fixtureFile: 'collections.json'});
    await mockApi.mockEndpoint({url: '**/diff/documents', fixtureFile: 'documents-from-collection.json', method: 'POST'});
    await mockApi.mockEndpoint({url: '**/duplicate', fixtureFile: 'duplicate.json', method: 'POST'});

    await page.goto('/collections?sourceProjectId=elibrary&sourceCollectionId=1&targetProjectId=Project2&targetCollectionId=1&linkRole=relates_to&config=Default&compareAs=Workitems&sourceSpaceId=Testing&sourceDocument=Test+Specification&targetSpaceId=Testing&targetDocument=Test+Specification');
  });

  test('collections pairs request', async ({page}) => {
    // The request we are asserting on is fired by the app while the page loads, and beforeEach has
    // already awaited that load - so attaching waitForRequest here can miss it.
    // Reload with the listener already armed so the ordering is guaranteed rather than lucky.
    const diffPostRequestPromise = page.waitForRequest(request => {
      return request.url().includes('/diff/collections') && request.method() === "POST";
    });
    await page.reload();
    // Reload after registering the listener so the request can't fire before we start waiting
    // (the beforeEach navigation may already have sent it on slower browsers, e.g. firefox).
    await page.reload();

    const diffPostRequest = await diffPostRequestPromise;
    const postData = JSON.parse(diffPostRequest.postData() || '{}');

    expect(postData.leftCollection.projectId).toBe("elibrary");
    expect(postData.rightCollection.projectId).toBe("Project2");
  });

  test('page header', async ({ page }) => {
    // Verify the main title and extension info
    await expect(page.locator('.app-header .app-title')).toHaveText("Diff/merge of Polarion Collections");
    await expect(page.locator('.app-header .extension-info')).toHaveText("v5.1.2 | 2025-03-17 14:48");

    // Verify the left collection details
    await expect(page.getByTestId('LEFT-collection').locator(".path-label:has-text('project')")).toHaveText("project:");
    await expect(page.getByTestId('LEFT-collection').locator(".path-label:has-text('collection:')")).toHaveText("collection:");

    await expect(page.getByTestId('LEFT-collection').locator(".path-value").nth(0)).toHaveText("E-Library");
    await expect(page.getByTestId('LEFT-collection').locator(".path-value").nth(1)).toHaveText("Specification v1.0");


    // Verify the right collection details
    await expect(page.getByTestId('RIGHT-collection').locator(".path-label:has-text('project')")).toHaveText("project:");
    await expect(page.getByTestId('RIGHT-collection').locator(".path-label:has-text('collection:')")).toHaveText("collection:");

    await expect(page.getByTestId('RIGHT-collection').locator(".path-value").nth(0)).toHaveText("Drive Pilot");
    await expect(page.getByTestId('RIGHT-collection').locator(".path-value").nth(1)).toHaveText("Software Specification v.1");

    await expect(page.getByTestId('LEFT-space').locator(".path-label")).toHaveText("space:");
    await expect(page.getByTestId('LEFT-space').locator(".path-value")).toHaveText("Testing");


    const createDocumentButton = page.getByTestId('create-document-button');
    await expect(createDocumentButton).toBeVisible();
  });

  test('click create document button', async ({ page }) => {
    // Wait for the button to be visible
    const createDocumentButton = page.getByTestId('create-document-button');
    await expect(createDocumentButton).toBeVisible();

    // Click the button
    await createDocumentButton.click();

    // Verify the expected behavior (e.g., modal becomes visible)
    const targetConfigurationModal = page.getByTestId('target-configuration-modal');
    await expect(targetConfigurationModal).toBeVisible();

    // Verify the presence of the "Cancel" button
    const cancelButton = targetConfigurationModal.locator('button', { hasText: 'Cancel' });
    await expect(cancelButton).toBeVisible();

    // Verify the presence of the "Create Document" button
    const createButton = targetConfigurationModal.locator('button', { hasText: 'Create Document' });
    await expect(createButton).toBeVisible();

    // Click the "Create Document" button
    await createButton.click();

    // Verify the modal is no longer visible
    await expect(targetConfigurationModal).not.toBeVisible();

    const successAlert = page.getByTestId('app-alert-title');
    await expect(successAlert).toBeVisible();
  });

  test('click cancel button in create document modal', async ({ page }) => {
    // Wait for the button to be visible
    const createDocumentButton = page.getByTestId('create-document-button');
    await expect(createDocumentButton).toBeVisible();

    // Click the button
    await createDocumentButton.click();

    // Verify the expected behavior (e.g., modal becomes visible)
    const targetConfigurationModal = page.getByTestId('target-configuration-modal');
    await expect(targetConfigurationModal).toBeVisible();

    // Click the "Cancel" button
    const cancelButton = targetConfigurationModal.locator('button', { hasText: 'Cancel' });
    await cancelButton.click();

    // Verify the modal is no longer visible
    await expect(targetConfigurationModal).not.toBeVisible();
  });

  test('control pane', async ({ page }) => {
    expect(await page.locator('.control-pane.expanded').count()).toEqual(0);

    const expandButton = page.locator('.control-pane .expand-button');
    await expect(expandButton).toBeVisible({visible: true});
    if (await expandButton.isVisible()) {
      await expandButton.click();
      expect(await page.locator('.control-pane.expanded').count()).toEqual(1);
    }

    await expect(page.locator(".control-pane .controls label[for='source-document']")).toHaveText("Source documents:");
    await expect(page.locator("#source-document")).toHaveValue("Testing/Test Specification");

    await expect(page.locator(".control-pane .controls label[for='target-type']")).toHaveText("Compare:");
    await expect(page.locator("#target-type")).toHaveValue("Workitems");

    await expect(page.locator(".control-pane .controls label[for='configuration']")).toHaveText("WorkItems configuration:");
    await expect(page.locator("#configuration")).toHaveValue("Default");

    await expect(page.locator(".control-pane .controls label[for='outline-numbers']")).toHaveText("Show difference in outline numbers");
    await expect(page.locator("#outline-numbers")).toBeChecked({checked: false});

    await expect(page.locator(".control-pane .controls label[for='counterparts-differ']")).toHaveText("Counterpart WorkItems differ");
    await expect(page.locator("#counterparts-differ")).toBeChecked({checked: false});

    await expect(page.locator(".control-pane .controls label[for='compare-enums-by-id']")).toHaveText("Compare enums by ID");
    await expect(page.locator("#compare-enums-by-id")).toBeChecked({checked: false});

    await expect(page.locator(".control-pane .controls label[for='allow-reference-wi-merge']")).toHaveText("Allow reference work item merge");
    await expect(page.locator("#allow-reference-wi-merge")).toBeChecked({checked: false});

    await expect(page.locator(".control-pane .controls label[for='hide-chapters']")).toHaveText("Hide chapters if no difference");
    await expect(page.locator("#hide-chapters")).toBeChecked({checked: true});

    await expect(page.locator(".control-pane .controls label[for='swap-colors']")).toHaveText("Swap diff colors");
    await expect(page.locator("#swap-colors")).toBeChecked({checked: false});

    await expect(page.locator(".control-pane .controls label[for='paper-size']")).toHaveText("Paper size:");
    await expect(page.locator("#paper-size")).toHaveValue("A4");

    await expect(page.locator(".control-pane .controls label[for='orientation']")).toHaveText("Orientation:");
    await expect(page.locator("#orientation")).toHaveValue("landscape");
  });

  test('control pane change source document', async ({ page }) => {
    expect(await page.locator('.control-pane.expanded').count()).toEqual(0);

    const expandButton = page.locator('.control-pane .expand-button');
    await expect(expandButton).toBeVisible({visible: true});
    if (await expandButton.isVisible()) {
      await expandButton.click();
      expect(await page.locator('.control-pane.expanded').count()).toEqual(1);
    }

    await expect(page.locator(".control-pane .controls label[for='source-document']")).toHaveText("Source documents:");
    await expect(page.locator("#source-document")).toHaveValue("Testing/Test Specification");


    // Select a different source document
    await pickOption(page, "source-document", "Specification / Administration Specification");

    // Verify the selection is reflected in the URL and the header updates with the new source document
    await expect(page).toHaveURL(/sourceSpaceId=Specification/);
    await expect(page.locator("#source-document")).toHaveValue("Specification/Administration Specification");
    const header = page.getByTestId('LEFT-doc-title');
    await expect(header).toHaveText("Administration SpecificationHEAD (rev. 9487)");
  });

  test('control pane change to source document with URL-reserved characters in its ID', async ({ page }) => {
    const documentId = "R&D #1 = Specification";
    const collections = JSON.parse(fs.readFileSync(fixturesDir + "collections.json", "utf8"));
    const pairedDocument = collections.pairedDocuments.find(pair => pair.leftDocument.id === "Catalog Specification").leftDocument;
    pairedDocument.id = documentId;
    pairedDocument.title = documentId;
    pairedDocument.locationPath = `Specification/${documentId}`;
    await page.route('**/diff/collections', route => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(collections) }));
    await page.reload();

    await page.locator('.control-pane .expand-button').click();
    await pickOption(page, "source-document", `Specification / ${documentId}`);

    // The view finds the selected document by the IDs read back from the URL, so it only shows up if they survived
    await expect(page.getByTestId('LEFT-doc-title')).toContainText(documentId);
    await expect(page.locator("#source-document")).toHaveValue(`Specification/${documentId}`);
    const url = new URL(page.url());
    expect(url.searchParams.get('sourceSpaceId')).toBe("Specification");
    expect(url.searchParams.get('sourceDocument')).toBe(documentId);
    expect(url.searchParams.get('linkRole')).toBe("relates_to");
    expect(url.hash).toBe("");
  });

  test('first source document is selected when opened without source document parameters', async ({ page }) => {
    // The Collections topic opens the viewer without 'sourceSpaceId'/'sourceDocument': the control pane
    // selects the first paired document, and the diff must appear without a page reload.
    await page.goto('/collections?sourceProjectId=elibrary&sourceCollectionId=1&targetProjectId=Project2&targetCollectionId=1&linkRole=relates_to&config=Default&compareAs=Workitems');

    await expect(page.getByTestId('LEFT-doc-title')).toHaveText("Administration SpecificationHEAD (rev. 9487)");
    await expect(page.getByTestId('app-alert-title')).toHaveCount(0);
    await expect(page).toHaveURL(/sourceSpaceId=Specification/);
  });

  test('documents are compared in the revisions their collections hold them in', async ({ page }) => {
    const collections = JSON.parse(fs.readFileSync(fixturesDir + "collections.json", "utf8"));
    const [first, second, third] = collections.pairedDocuments;
    first.leftDocument.revision = "100";
    first.rightDocument = { ...first.leftDocument, projectId: "Project2", revision: "200" };
    second.leftDocument.revision = "101";
    second.rightDocument = { ...second.leftDocument, projectId: "Project2", revision: "201" };
    third.rightDocument = { ...third.leftDocument, projectId: "Project2" };
    await page.route('**/diff/collections', route => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(collections) }));

    const requestedRevisions = (documentId) => page.waitForRequest(request =>
        request.url().endsWith('/diff/documents') && request.postDataJSON().leftDocument.name === documentId)
        .then(request => [request.postDataJSON().leftDocument.revision, request.postDataJSON().rightDocument.revision]);

    let revisions = requestedRevisions("Administration Specification");
    await page.goto('/collections?sourceProjectId=elibrary&sourceCollectionId=1&targetProjectId=Project2&targetCollectionId=1&linkRole=relates_to&config=Default&compareAs=Workitems');
    expect(await revisions).toEqual(["100", "200"]);

    await page.locator('.control-pane .expand-button').click();
    revisions = requestedRevisions("Catalog Specification");
    await pickOption(page, "source-document", "Specification / Catalog Specification");
    expect(await revisions).toEqual(["101", "201"]);

    // A document without a revision is compared in HEAD: the revisions of the previous pair must not stay
    revisions = requestedRevisions("Product Specification");
    await pickOption(page, "source-document", "Specification / Product Specification");
    expect(await revisions).toEqual([null, null]);
  });

  test('missing counterpart is created from the revision the collection holds', async ({ page }) => {
    const collections = JSON.parse(fs.readFileSync(fixturesDir + "collections.json", "utf8"));
    collections.pairedDocuments.find(pair => pair.leftDocument.id === "Test Specification").leftDocument.revision = "100";
    await page.route('**/diff/collections', route => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(collections) }));
    // The mock of beforeEach does not match a URL with a query string
    await page.route('**/duplicate?*', route => route.fulfill({ status: 200, contentType: 'application/json', body: fs.readFileSync(fixturesDir + "duplicate.json", "utf8") }));
    await page.reload();

    await page.getByTestId('create-document-button').click();
    const duplicateRequest = page.waitForRequest(request => request.url().includes('/duplicate'));
    await page.getByTestId('target-configuration-modal').locator('button', { hasText: 'Create Document' }).click();

    expect(new URL((await duplicateRequest).url()).searchParams.get('revision')).toBe("100");
    await expect(page.getByTestId('app-alert-title')).toHaveText("Target document successfully created");
  });
})
