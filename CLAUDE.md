# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is a Polarion ALM extension providing document and work item comparison/merging capabilities. It consists of:
- **Java backend**: JAX-RS REST API integrated into Polarion (Java 21, Maven)
- **Vite UI** (`ui/`): standalone React application (Vite 8, React 19, TypeScript for new code)

## Common Commands

### Build and Test

```bash
# Full build (includes Java backend + the Vite UI build + tests)
mvn clean package

# Build and install to local Polarion instance
# Requires POLARION_HOME environment variable to be set
mvn clean install -P local-install-into-polarion

# Run Java tests only
mvn test

# Run tests with coverage report (available in target/site/jacoco)
mvn verify

# Skip JavaScript tests during build
mvn clean package -Dui.tests.skip=true

# The test phase runs BOTH JS suites: the Vitest suite inside the pinned Playwright Docker image, then
# the Playwright E2E suite (which needs the browsers - `npx playwright install` once in ui/).
# Escape hatches:
#   -Dui.tests.withoutDocker      run Vitest directly (no Docker on this host); the visual suites skip
#                          themselves outside the reference image, so pixels are simply not compared
#   -Dui.tests.npmExtraArgs="-- --exclude **/*.visual.test.tsx"    do not even load the visual suites (only with -Dui.tests.withoutDocker)
#   -Dui.playwright.install -Dui.playwright.installArgs=--with-deps    download the browser binaries (and OS deps)
#   -Dui.tests.e2e.skip       drop only the Playwright E2E suite, keeping Vitest and the coverage gate
```

### Frontend Development (in ui/ directory)

```bash
# Install dependencies
npm install

# Development server (proxies REST/assets to VITE_BASE_URL - see .env.development.template)
npm run dev

# Development server as the E2E suite runs it (loads .env.e2e, no Polarion proxy)
npm run dev:e2e

# Build for production (vite, multi-page -> dist/app)
npm run build

# Type-check
npm run typecheck

# Run Playwright E2E tests (interactive)
npm run e2e

# Run Playwright E2E tests (headless)
npm run e2e:headless
```

The UI is a **Vite** multi-page app (not Next.js). Each Polarion entry point is its own HTML entry:
`index.html` (the admin pages, chosen by `?feature=<id>`), `topics.html` (the four Diff Tool navigation
topics, chosen by `?topic=<id>`), plus `documents.html`, `collections.html` and `workitems.html` for the
diff/merge viewer. The three viewer filenames are a public contract: `src/formext/openDocumentsDiff.ts`
and `src/topics/open{WorkItems,Collections}Diff.ts` open them by literal URL. Do not rename them.

`npm run build` is **two** Vite invocations, in this order:

1. `vite build` - the multi-page SPA above, into `dist/app` (`emptyOutDir: true`).
2. `vite build --config vite.formext.config.js` - library mode, appending the three Document Properties
   panels as fixed-name modules `dist/app/assets/{diffToolPanel,copyToolPanel,mergeToolPanel}.js`
   (`emptyOutDir: false`, so it must run second). The names are fixed because the server-rendered
   fragments import them by literal URL and call a named export.

The admin pages and all three Document Properties panels are built on the shared **react-sbb-polarion**
library (RSP), like the other migrated SBB Polarion extensions; the viewer predates it and does not use
it. `META-INF/hivemodule.xml` is the source of truth for which extenders point at the React app
(`.../ui/app/index.html?feature=<id>`); all six now do, and `rest-api` deliberately still points at
`/polarion/diff-tool/rest/swagger`. See `ui/README.md` for the details, including why the viewer's page
shell is `.diff-app` rather than `.app`.

The **Documentation** entry opens a documentation site built on RSP's `DocPage` (sidebar, search, breadcrumb,
prev/next, "on this page"), the same setup as pdf-exporter and docx-exporter. Its articles are the markdown files
of `ui/src/docs/docs.config.json` (Quick Start, User Guide, Configuration, Velocity API), each rendered by its own
markdown2html execution in the pom into `webapp/diff-tool-app/html/` next to `about.html` - all in
`generate-sources`, one phase before the frontend build, because `npm run build` builds the documentation search
index from that HTML and fails when an article is missing. The index (`ui/src/docs/search-index.json`) is
generated, not committed. An article added to the manifest needs its own markdown2html execution, or the build
fails. See [`ui/README.md`](ui/README.md#the-documentation-site).

All three Document Properties panels are laid out by **one row model**, in `src/formext/formRows.tsx` +
`diff-tool.css`, with `PanelShell.tsx` as the frame they share. It is the row model pdf-exporter and
docx-exporter lay their export form out with, ported here deliberately: the three extensions each
contribute a panel to the same properties pane, so a change to one is worth making in the others. A row is
a three-track grid - a checkbox gutter, a 148px label column, the control - so every checkbox, label and
control of a panel lands on one of three shared x positions, which the legacy per-row flex lines did not
do. No panel writes `<div className="property-wrapper">` by hand any more. There is no two-column
variant of a section: the exporters' form is also an export dialog, these panels are only ever in the
~360px pane.

A panel reports an operation through **toasts** (`reporting.ts`), the same ones every administration page
of this extension raises; only what describes a *state* stays in the form (a list that could not be
loaded, and the document a copy created). Two things a toast in a shadow root needs that an administration
page does not: its stylesheet has to be inside the root, so `diff-tool.css` imports
`sonner/dist/styles.css` and Vite inlines it into both roots; and since `toast()` broadcasts to **every**
mounted `Toaster` and this extension puts several panels on one page, `ToastHost.tsx` makes the newest host
the only one that renders, and empties the queue when the reporting changes hands so one panel's report
cannot be replayed into another.

The navigation topics are React too, since `topics.html` replaced the nav-topic JSPs and the Java
widget renderers that rendered their tables (`widgets/`, deleted). `ch.sbb.polarion.extension.diff_tool.
navigation` points each node at `topics.html?topic=<node id>`, and the tables are built in
`src/topics/` from the plain values `/projects/{id}/{workitems,collections,documents}/search` return.

The **Documents diff to PDF** topic (`documents-diff-to-pdf`, `src/topics/DocumentsBatchPage.tsx`) exports the diffs of several
document pairs to PDF, one file per pair. It renders each pair in the real viewer, in a hidden same-origin
frame (`src/topics/batch/hiddenDiffFrame.ts`): `documents.html?embed=pdf-export` renders without its control
pane, takes its view options from the query string (`src/embed/exportMode.ts`) and reports progress, errors and
readiness with `postMessage` (`src/embed/messages.ts`, `useEmbedReporter.ts`). The page then serializes the
frame exactly as the viewer's own Export does (`src/services/pdfExport.ts`, shared with `ControlPane`), posts
it to `/conversion/html-to-pdf` and downloads the PDF. One pair at a time, by design. A pair's target is the
document of the same space and name in the target project, looked up with `POST
/projects/{id}/documents/resolve`; the user can override it and choose a revision per side. The legacy
`webapp/diff-tool/{css/common.css,js/*}` went with them; that context now serves only the REST API and the
three Document Properties fragments.

Playwright browser binaries are not installed by the Maven build; run `npx playwright install` in
`ui/` once, or build with `-Dui.tests.e2e.skip=true`. CI needs neither: its Maven build runs the Vitest
suite in the pinned Docker image and skips the E2E suite, which has its own per-browser job.

### Single Test Execution

```bash
# Run single Java test class
mvn test -Dtest=DiffServiceTest

# Run specific test method
mvn test -Dtest=DiffServiceTest#testDiffDocuments
```

## High-Level Architecture

### Backend-Frontend Communication

- **Dual REST Endpoints**:
  - `/polarion/diff-tool/rest/internal/*` - session-based auth for internal Polarion UI
  - `/polarion/diff-tool/rest/api/*` - bearer token auth for external access
- **Controller Pattern**: ApiControllers wrap InternalControllers with `polarionService.callPrivileged()` for privilege escalation
- **Authentication Detection**: the UI auto-detects the mode from `VITE_BEARER_TOKEN` (see `ui/src/services/useRemote.ts`): set, it uses `/api` with a bearer header; unset, `/internal` with the Polarion session

### Core Service Architecture

**DiffService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/DiffService.java):
- Core diffing engine using DaisyDiff library
- Performs bidirectional diffing (left-to-right AND right-to-left with reversed styles) for better visual results
- Implements "moved items" detection by creating surrogate pairs to show items in both original and new positions
- Uses DiffLifecycleHandlers pipeline for HTML preprocessing/postprocessing:
  - IdsHandler: Removes/replaces element IDs to avoid false diffs
  - LinksHandler: Normalizes work item links
  - ImageHandler: Handles embedded images
  - EnumReplaceHandler: Optionally compares enums by ID vs name
  - OuterWrapperHandler: Wraps content to fix DaisyDiff edge cases
- Caches work items per document via DocumentWorkItemsCache for performance

**DocumentsChapterMergeService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/DocumentsChapterMergeService.java):
- Copies or moves a chapter of one document, with everything below it, into another document ("Documents Merge" panel)
- Creates work items the way `MergeService.fixReferencedWorkItem` does - `createWorkItem` + `merge` + `insertNode` -
  but **never links a copy to its origin**, which is why none of `MergeService`'s own paths can be used: they resolve
  counterparts by a link role. Counterparts inside the copied chapter come from the context's own id mapping instead
- Heading levels come from Polarion: `IStructureNode.addChild` gives an attached heading the level of its parent + 1
- `IModule.moveIn` takes a work item over **with everything below it**, so in move mode a work item whose parent is moved
  along with it is already attached to that parent in the target document. It is left there (`alreadyPlacedUnder`): adding
  a node which is already its parent's child is refused by Polarion with "Node has been added before."
- Writes the document page only for the text between work items (`DocumentsContentHandler.copyFreeContent`), which has no
  API of its own. It is spliced around the anchor it belongs to, so the rest of the page stays byte-identical. Work items
  themselves go in through the Polarion API
- Copies comments through `CommentsCopier` (shared with `DocumentCopyService`): the comments of a copied work item and the
  document comments written on the copied text. Comment IDs change, so the markers which anchor a comment to a piece of
  text are re-pointed with `CommentUtils.remapComments`. Document comments which refer to a merged work item
  (Polarion's `referredWorkItem`, used for a referenced work item) go along and refer to its counterpart. Comments
  of a work item which did not make it into the target document are not copied
- Runs in the background (`service/job/ChapterMergeJobsService`), because a big chapter does not fit into one HTTP
  request. The job mechanics are generic's `AsyncJobsService` over one static `JobsRegistry` (package
  `ch.sbb.polarion.extension.generic.jobs`, shared with the exporters and the excel-importer): running as the
  scheduling user, ending the session, polling, expiring results. `ChapterMergeJobsService` adds only what is particular
  to a merge: the cache eviction, the bounded executor and the 429. Do not re-implement job mechanics here - change
  generic. A merge has a hard limit on how long it may run (`chapter.merge.timeout`, 60 minutes by default, counted from
  the moment the merge is handed over, so it covers the wait for a thread). Polarion's own job API is not used for it -
  `ProjectDuplication*` still is
- The deadline **asks the merge to stop** rather than declaring it over (`TimeoutPolicy.COOPERATIVE`). `DocumentsChapterMergeService` takes an
  `abortRequested` supplier and checks it between work items, where nothing of the merge is in the target document
  yet: it throws out of the write transaction, which is rolled back, and only then is the merge reported as failed.
  Declaring a merge over while its thread keeps writing (what `CompletableFuture.orTimeout` does) would have this
  service report "not merged" of a document which is about to change. Past the last work item the merge is no longer
  asked: what is left is the write itself, which is the result the caller wanted
- What the server takes at once is bounded, unlike the cached pool this started out with: `CONCURRENT_MERGES` merges
  run and `QUEUED_MERGES` wait (generic's `JobsRegistry.Builder.maxConcurrentJobs`), and one beyond that is answered
  with 429 (`QueueFullException`, the same refusal the execution queue uses). A merge is a long write operation on two
  documents, and a caller can ask for them faster than they finish. A merge which times out or is stopped while it
  still waits for a thread has written nothing: it is taken out of the queue and never runs. A merge asked for while
  the extension stops is refused with generic's `JobsRegistryShutDownException` (503), not as a full queue
- Whether the caller may merge at all is decided by `MergeInternalController` before the merge is handed over, and
  answered with 403. `DocumentsChapterMergeService` checks it again, but only once it has a thread and has read both
  documents - by then an unauthorized caller has already taken a place in the queue
- The merge asks nothing of the request which started it: the servlet container recycles the request object once the
  response is written. Whatever needs that request is done in `startJob`, on the REST thread - the documents cache is
  keyed by user, and so is the user the merge runs as
- A merge thread does **not** inherit the user of the request which started it, and a call of nobody is answered by
  Polarion with unresolvable objects: a document of an existing project then reads as "Project '...' not found". The
  service therefore takes the `Subject` along and runs the merge as that user
- Who ends that user's session depends on how the call authenticated itself. A call from the Polarion UI carries an
  XSRF token and shares the session of that UI, which is not the merge's to end. A call which authenticated itself got
  a session of its own, which `LogoutFilter` would end with the response of the request that started the merge, so
  `MergeApiController` asks for it to be kept (generic's `RequestContextUtil.keepSessionAlive`, the `ASYNC_SKIP_LOGOUT` flag the
  exporter extensions use for their async exports) and the merge ends it when it is over. The flag is set before the
  merge is started, since `startJob` is where it is read, so a call which never gets that far - refused parameters, a
  document which cannot be read - gives the session back (`RequestContextUtil.releaseSession`): the merge which was to
  end it is not running. Once the merge has started it owns the session, and a later failure of the request leaves
  the session to it
- The REST contract is the pdf-exporter's, with generic's `JobDetails` / `JobStatus` DTOs and `JobResponses`:
  `POST /merge/chapter` answers 202 with the job in the `Location` header,
  polling that job answers 202 while it runs (with what the merge is doing right now) and redirects to
  `.../result` once it is over, and 409 names what went wrong if there is no result. A merge which did not do what was
  asked of it reports that in its `MergeResult`, so only a merge which threw is a failed job
- The cleaner of the registry, started by `ExtensionBundleActivator` (`ChapterMergeJobsService.startCleaner`, stopped
  with the merge threads by `ChapterMergeJobsService.shutdown`, which asks running merges to stop and never interrupts
  their threads), drops the results of finished merges
  `chapter.merge.result.timeout` (30 minutes by default) after the merge was **over**, not after it was asked for: a
  merge which ran longer than that would otherwise be expired the moment it finished, and that is the merge whose
  result took the longest to produce

**DocumentLayoutDiffService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/DocumentLayoutDiffService.java):
- Diffs the work item layouts of two documents for the viewer's "Layout" mode (`POST /diff/documents-layout`)
- Pairs layouts by work item type, in the left order; a right-only type goes after the common type before it there.
  Diffs the label, the layouter, three on/off properties (`fieldsAtEndAsTable`,
  `hidden`, `noPageBreak`) and three field lists: `fieldsAtStart`, `fieldsAtEnd`, `sidebarWorkItemFields`
- Polarion often stores an on/off property as a key without a value: only `true` turns it on
- Matches the fields of a list **by field ID** (`LayoutFieldAlignment`); a field listed twice is matched by occurrence.
  The matched fields which keep their order are the longest common subsequence, any other matched field is `MOVED`.
  A moved field has two rows with the same `key`, which is what the merge selects. A field can move between
  `fieldsAtStart` and `fieldsAtEnd`, never to or from the sidebar
- A field token is `<fieldId>[:no-structure | :{role1;role2}][ as <renderType>]`, parsed by `LayoutFieldToken`.
  Two tokens are equal if they render the same, so the link roles are compared as a set

**DocumentLayoutMergeService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/DocumentLayoutMergeService.java):
- Writes the work item configuration a *document* holds - the rendering layout of a work item type and the document's
  list of allowed types. Project configuration is never modified
- Document copy and chapter merge use it to copy a layout and allow its type in the target document
- The "Layout" merge (`MergeService.mergeDocumentsLayout`, `POST /merge/documents-layout`) uses it to apply selected
  differences. A layout of the source document only is created, a layout of the target document only is deleted
- Work items name their layout by its position in the list (`|layout=N` in the anchor, none means 0). A layout which a
  work item uses is not deleted, as in Polarion's own dialog; headings do not count. References to later layouts move
  up by one (`WorkItemLayoutReferences`, one pass over the page: `IStructureNode.getLayout` parses it per call)
- The renumbered page is written with `setValue(KEY_HOMEPAGECONTENT, ...)`, as Polarion's editor does:
  `IModule.setHomePageContent` puts a line break after every part of the page (`Module.checkPartsHaveNewLine`)
- The merge is refused (`targetModuleNotModifiable`) unless `IModule.can().manageDocument()`, the permission
  Polarion's Work Item Presentation dialog asks for
- Field differences are selected by their diff `key`. `LayoutFieldsMerge` aligns the lists again with the same code, so
  the merge applies what the diff showed. An added or moved field goes after the nearest field before it in the
  source list which is in place in the target. With every difference selected, the target lists equal the source ones.
  The keys come from the diff's left-against-right alignment, so a merge into the left document mirrors those rows
  (`LayoutFieldAlignment.mirror`) rather than aligning the documents the other way round
  Tokens are written verbatim, so the render style and link role filter go along
- Keys refer to the diff the user saw, so the merge is refused if either document changed since then.
  A link role the target project does not know is still written and reported as a warning

**MergeService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/MergeService.java):
- Handles all merge operations (documents, work items, fields, content)
- Multi-pass transactional approach:
  1. Create/delete work items
  2. Update fields and move items within document
  3. Handle referenced work items moved out
  4. Re-insert items deleted from affected external documents
- Rich text transformation: replaces work item links with paired counterparts
- Uses Polarion's DLE (Document Level Editor) APIs for document manipulation
- Implements revision conflict detection before merging

**PolarionService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/PolarionService.java):
- Facade over Polarion APIs (ITrackerService, IProjectService, ISecurityService, etc.)
- Manages work item pairing logic using link roles with parallel processing (ExecutorService with 2 threads)
- Authorization checks via AuthorizationSettings (role-based per project)
- Document work items caching by user subject

**ExecutionQueueService** (src/main/java/ch/sbb/polarion/extension/diff_tool/service/ExecutionQueueService.java):
- Queues heavy operations across 9 configurable workers to prevent Polarion server overload
- Worker 0 = bypass queue (direct execution)
- Includes queue size limits and CPU load monitoring

### Settings Management

**NamedSettings Pattern** (from ch.sbb.polarion.extension.generic framework):
- WorkItemsDiffSettings, FieldsDiffSettings, AuthorizationSettings, ExecutionQueueSettings extend GenericNamedSettings
- Stored per-scope (global/project/space) in Polarion
- Registered in DiffToolRestApplication constructor via NamedSettingsRegistry

**WorkItemsDiffSettings**:
- Defines WorkItemsDiffModel with:
  - `diffFields`: which work item fields to compare/merge
  - `hyperlinkRoles`, `linkedWorkItemRoles`: which links to preserve during merge
  - `statusesToIgnore`: work items with these statuses excluded from diff

**FieldsDiffSettings** (feature `fields-diff`):
- Defines FieldsDiffModel with `diffFields`: the IDs of the custom document fields the "Fields" mode diffs
- A strict whitelist: a field not listed is neither diffed nor merged. The default lists no field
- Read in the scope of the left document's project (`PolarionService.getFieldsDiffModel`), like WorkItemsDiffSettings
- The viewer carries the configuration name as the `fieldsConfig` URL parameter, separate from `config`.
  `POST /diff/documents-fields` and `POST /merge/documents-fields` take it as `configName`; the merge skips
  unlisted fields with a warning
- `GET /projects/{id}/document-fields` lists the custom fields of all document types for the admin page

**AuthorizationSettings**:
- Controls which Polarion roles can perform merge operations per project
- Checked via PolarionService.userAuthorizedForMerge()

**ExecutionQueueSettings**:
- Maps features (DIFF, MERGE, etc.) to worker queues (1-9)
- Configurable queue sizes and thread counts

### Key Utilities

**DiffToolUtils** (src/main/java/ch/sbb/polarion/extension/diff_tool/util/DiffToolUtils.java):
- Wrapper for DaisyDiff HTML comparison
- Style application (converts CSS classes to inline styles for PDF export)
- Surrogate tag wrapping/unwrapping to fix DaisyDiff edge cases

**DocumentWorkItemsCache** (src/main/java/ch/sbb/polarion/extension/diff_tool/util/DocumentWorkItemsCache.java):
- Singleton cache keying by document+revision+user subject
- Critical for performance when comparing documents with many work items

**CommentUtils** (src/main/java/ch/sbb/polarion/extension/diff_tool/util/CommentUtils.java):
- Extracts/removes/appends Polarion comments in rich text fields
- Used when preserveComments=true to maintain target comments during merge

**WorkItemsDiffModelCachedResource** (src/main/java/ch/sbb/polarion/extension/diff_tool/util/WorkItemsDiffModelCachedResource.java):
- Caches WorkItemsDiffModel configuration per project/config name
- WorkItemsDiffModel defines which fields to diff/merge, link roles, statuses to ignore

**OutlineNumberComparator** (src/main/java/ch/sbb/polarion/extension/diff_tool/util/OutlineNumberComparator.java):
- Custom comparator for document outline numbers (e.g., "1.2.3-1" < "1.2.3-10")
- Handles complex numbering schemes with multiple segments and suffixes

## Important Technical Details

### Bidirectional Diffing Strategy

The extension performs diffs in BOTH directions (A→B and B→A) with style reversal:
- This solves visual asymmetry issues in DaisyDiff
- Produces more intuitive results for users comparing documents
- ReverseStylesHandler swaps add/remove CSS classes for reverse direction

### "Moved Items" Detection

When work items move positions within a document:
- Creates surrogate pairs showing the item in BOTH old and new positions
- One marked as "removed from" (old position), one as "added to" (new position)
- Allows users to see the movement clearly in the diff view

### Rich Text Link Transformation During Merge

When merging rich text fields containing work item links:
- Links to work items are replaced with links to their paired counterparts in target project
- Preserves semantic meaning across project boundaries
- Example: Link to "ProjectA-WI-123" becomes link to "ProjectB-WI-456" if they're paired via link role

### Document Structure Manipulation

- Uses Polarion's `IModule.IStructureNode` API for document tree operations
- Handles complex parent-child relationships during move operations
- Implements workaround for Polarion bug when moving items from position 0

### Performance Considerations

- **Parallel Processing**: Work item pairing uses thread pool (default 2 threads)
- **Caching**: DocumentWorkItemsCache and WorkItemsDiffModelCachedResource reduce repeated API calls
- **Queue Management**: ExecutionQueueService prevents server overload during heavy operations
- **Configurable Chunk Size**: `ch.sbb.polarion.extension.diff-tool.chunk.size` property controls parallel REST requests (default: 2)
- **Chapter Merge Timeouts**: `chapter.merge.timeout` (60 min) limits one merge, `chapter.merge.result.timeout` (30 min) how long its result is kept - both in `DiffToolExtensionConfiguration`

### Testing Polarion Extensions

- Unit tests use mocked Polarion services (ITrackerService, IProjectService, etc.)
- Integration tests require Polarion dependencies extracted via [polarion-artifacts-deployer](https://github.com/SchweizerischeBundesbahnen/polarion-artifacts-deployer)
- Frontend has two layers: Vitest browser mode (real Chromium via Playwright) for components, visual
  regression and axe-core accessibility scans, and Playwright specs in `ui/e2e/` for the viewer
  end-to-end. Only the Vitest layer runs in the Maven `test` phase; see `ui/README.md`

### Deployment and Installation

After building (`mvn clean package`):
1. Copy `target/ch.sbb.polarion.extension.diff-tool-<version>.jar` to `<polarion_home>/polarion/extensions/ch.sbb.polarion.extension.diff-tool/eclipse/plugins/`
2. Clear `<polarion_home>/data/workspace/.config` folder
3. Restart Polarion service

For development, use: `mvn clean install -P local-install-into-polarion` with `POLARION_HOME` environment variable set.

## Configuration in Polarion

### Enable in Project

1. Document Properties Sidebar:
   ```xml
   <extension id="diff-tool" label="Documents Comparison" />
   <extension id="copy-tool" label="Documents Copy" />
   <extension id="merge-tool" label="Documents Merge" />
   ```

2. Navigation Topics:
   ```xml
   <topic id="diff-tool"/>
   ```

### Performance Tuning

In `polarion.properties`:

```properties
ch.sbb.polarion.extension.diff-tool.chunk.size=2
ch.sbb.polarion.extension.diff-tool.chapter.merge.timeout=60
ch.sbb.polarion.extension.diff-tool.chapter.merge.result.timeout=30
```

Increase the chunk size for faster processing, but may overload server. The two chapter merge properties are
minutes: how long a merge may run, and how long its result is kept for the panel which polls it.

## Code Quality

- **SonarCloud Integration**: Quality gate must pass before merging
- **Pre-commit Hooks**: Configured in `.pre-commit-config.yaml` (run automatically via maven plugin)
- **Coverage Reports**: Generated by JaCoCo (Java) and Vitest/istanbul (JavaScript, 80% gate - see the
  scoping note in `ui/vitest.config.ts`)
- **Code Smells**: Actively monitored and fixed (see recent commits)

## Related Extensions

- **PDF-Exporter** (v9+): Used for HTML to PDF conversion in ConversionService
- **Generic Extension Framework** (v15.9.0, from the parent POM): Provides base classes for settings, REST
  controllers, servlet integration, and - via its `ui-build-react-app` profile, activated by the presence of
  `ui/package.json` - the whole React/Vite build

## Important Notes

- All contributors must have an active Polarion license (see CONTRIBUTING.md)
- Extension only supports Polarion 2512+ (as of version 5.0.0)
- REST API documented in `docs/openapi.json`
- Velocity context functions available: `$diffTool.diffText()`, `$diffTool.diffHtml()`, `$diffTool.diffWorkItems()`

## GitHub PR Code Reviews (Automated Workflow)

**Philosophy**: Reviews should be **terse, actionable, and problem-focused**. No praise, no analysis of unchanged code.

**When reviewing PRs via the automated workflow:**
- ONLY review lines changed in the PR diff
- ONLY report actual problems (bugs, security issues, breaking changes, missing tests)
- Use terse format: `[file:line] Problem - Fix: Solution`
- If no issues found, say "No issues found." and stop
- Do NOT: praise code quality, review unchanged code, suggest optional improvements, analyze performance if not changed

**Review categories:**
- 🔴 **Critical**: Bugs, security vulnerabilities, breaking changes
- 🟡 **Important**: Missing tests for new functionality, significant issues

### Skip Reviews For (Automated Tools Handle These)

**The following are already checked by automated tools - DO NOT comment on them:**

**Code Formatting & Style** (handled by Maven plugins + pre-commit hooks):
- Java code formatting (Spotless/google-java-format)
- Import organization
- Indentation and whitespace
- Line length
- Code style consistency

**Static Analysis** (handled by Maven plugins):
- SonarCloud integration for code quality
- SpotBugs for bug detection
- Checkstyle for style violations
- PMD for code quality issues

**Testing** (handled by Maven + Surefire/Failsafe):
- Test execution and coverage
- JUnit test configuration
- JavaScript test execution (Vitest, dockerized)
- Integration test setup

**Security & Compliance** (handled by pre-commit hooks):
- Sensitive data leak detection (gitleaks)
- Internal URL/email exposure
- UE numbers and DEV ticket numbers
- Secret scanning

**YAML & Documentation** (handled by pre-commit hooks):
- YAML formatting (yamlfix)
- GitHub Actions validation (actionlint, zizmor)
- Commit message format (commitizen)

**Don't suggest these common patterns (already established in codebase):**
- Using Lombok annotations
- JAX-RS patterns for REST endpoints
- OSGi bundle structure
- Polarion extension patterns from parent POM
- Maven plugin configurations already in use
- JavaScript testing with Vitest + react-sbb-polarion test helpers
- Shadow-root mounting for form-extension panels (`ui/src/formext/shadowMount.ts`)
- Accessibility cases in each page's own test file (`pageViolations()`, or `a11yViolations(panel.host)` for a
  panel), not in a separate `a11y.test.tsx`

### Project-Specific Review Focus

**DO focus on:**

1. **Security**:
    - Proper input validation in REST endpoints
    - SQL injection in queries (especially in settings/repository access)
    - XSS vulnerabilities in HTML processing
    - Path traversal in file operations
    - Secrets exposure in logs or error messages
    - CORS configuration if changed

2. **Polarion Integration**:
    - Correct OSGi service registration/unregistration
    - Proper transaction handling with Polarion API
    - Resource cleanup (sessions, connections)
    - Settings inheritance and overrides
    - Widget integration patterns

3. **PDF Export Logic**:
    - HTML transformation pipeline correctness
    - WeasyPrint service error handling
    - Image and table sizing calculations
    - CSS handling and internalization
    - Link resolution (internal vs external)

4. **Async Job Processing**:
    - Proper job lifecycle management
    - Timeout handling
    - Job cleanup and resource management
    - Concurrent job execution safety

5. **Breaking Changes**:
    - REST API endpoint changes
    - Settings structure changes
    - JavaScript API changes
    - OpenAPI specification updates
    - Backward compatibility with existing configurations

6. **Resource Management**:
    - Temporary file cleanup
    - Memory leaks in long-running jobs
    - Database connection handling
    - OSGi service lifecycle

7. **Multi-language Support**:
    - Proper localization handling (XLIFF)
    - Character encoding in exports
    - Velocity template rendering

8. **JavaScript Components**:
    - DOM manipulation safety
    - Event handler cleanup
    - API request error handling
    - Browser compatibility (if UI changes)
