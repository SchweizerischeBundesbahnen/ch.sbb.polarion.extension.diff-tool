# diff-tool UI

The React front end of the Polarion diff-tool extension: a [Vite](https://vite.dev/) **multi-page**
app, one HTML entry per Polarion entry point.

| Entry              | Served at                                                | Opened by                                                                |
| ------------------ | -------------------------------------------------------- | ------------------------------------------------------------------------ |
| `index.html`       | `/polarion/diff-tool-app/ui/app/index.html?feature=<id>` | the admin extenders in `META-INF/hivemodule.xml`                         |
| `topics.html`      | `/polarion/diff-tool-app/ui/app/topics.html?topic=<id>`  | the navigation nodes in `ch.sbb.polarion.extension.diff_tool.navigation` |
| `documents.html`   | `/polarion/diff-tool-app/ui/app/documents.html`          | `src/formext/openDocumentsDiff.ts`                                       |
| `collections.html` | `/polarion/diff-tool-app/ui/app/collections.html`        | `src/topics/openCollectionsDiff.ts`                                      |
| `workitems.html`   | `/polarion/diff-tool-app/ui/app/workitems.html`          | `src/topics/openWorkItemsDiff.ts`                                        |

Plus a second, library-mode build for the three Document Properties side panels:

| Module                    | Served at                                                | Imported by                            |
| ------------------------- | -------------------------------------------------------- | -------------------------------------- |
| `assets/diffToolPanel.js` | `/polarion/diff-tool-app/ui/app/assets/diffToolPanel.js` | `webapp/diff-tool/html/diff-tool.html` |
| `assets/copyToolPanel.js` | `/polarion/diff-tool-app/ui/app/assets/copyToolPanel.js` | `webapp/diff-tool/html/copy-tool.html` |
| `assets/mergeToolPanel.js` | `/polarion/diff-tool-app/ui/app/assets/mergeToolPanel.js` | `webapp/diff-tool/html/merge-tool.html` |

The three viewer filenames are a **public contract** - the callers above open them by literal URL and pass
extra state through `localStorage`. Do not rename them.

## Four surfaces

**Admin pages** (`index.html`) are built on the shared
[`react-sbb-polarion`](https://github.com/SchweizerischeBundesbahnen/react-sbb-polarion) library (RSP), like every other
migrated SBB Polarion extension: `PageLayout`, `About`, `ConfigurationButtons`, `RevisionsTable`,
`Toaster` and the generic control CSS all come from it. The page is chosen by `?feature=<id>`, where the
ids match the extender ids in `META-INF/hivemodule.xml` - see `src/features.tsx`. Root classes are
`<body class="sbb-ui">` plus `<div class="app standard-admin-page">`; both are a cross-extension
contract, not a local choice.

**The navigation topics** (`topics.html`, `src/topics/`) are the four Diff Tool entries in a project's
navigation: the root topic, the two pickers that choose what to compare, and the batch PDF export of
documents diffs (`DocumentsBatchPage.tsx`, `batch/`). The batch export renders each pair in the viewer itself,
embedded in a hidden frame (`documents.html?embed=pdf-export`, see `src/embed/`), so its PDF is exactly what the
viewer exports. The page is chosen by
`?topic=<id>`, where the ids are the node ids of `ch.sbb.polarion.extension.diff_tool.navigation` - see
`src/topics/topics.tsx`. They replaced the nav-topic JSPs and the Java widget renderers, so their tables are
built from the plain values `/projects/{id}/{workitems,collections}/search` returns rather than from
Polarion-rendered HTML. That is what lets them - like the panels - render with no Polarion-served
stylesheet, so Vitest can mount them with `ui/` alone. The shell is `.diff-topics.sbb-ui`, again not
`.app`; RSP's controls read their `--sbb-*` tokens off that `sbb-ui`.

**The diff/merge viewer** (the other three entries) predates RSP and does not use it. Its page shell is
`.diff-app`, deliberately not `.app`, because RSP claims `.app` for the admin shell. Vite emits CSS per
entry, so the two never share a stylesheet at runtime - but they do share the document under Vitest.

**The Document Properties panels** (`src/formext/`) are not part of the SPA at all. They are built by
`vite.formext.config.js` in **library mode**, which is what guarantees the fixed filenames and the
preserved named exports (`mountDiffToolPanel` / `mountCopyToolPanel` / `mountMergeToolPanel`) the
server-rendered fragments call.
`emptyOutDir: false`, so this build must run _after_ the SPA build - hence the two-step `npm run build`.

Each panel mounts into a **shadow root** on the fragment's div (`src/formext/shadowMount.ts`). The
Document Properties pane is one page shared by several extensions' panels - and by all of these - so
plain global CSS would collide. RSP's stylesheet and `src/formext/diff-tool.css` - the row layout all three
panels share, plus the toast styles a shadow root cannot see - are injected _inside_ the shadow (via
`?inline`), which also means nothing has to be `<link>`ed from a Polarion-served URL and the panels can be
tested with `ui/` alone.

Their data is **server-injected**, not fetched: `BaseFormExtension` puts the source document's identity,
the projects, link roles, configuration names and referenced-workitem behaviours into a single
`data-props` attribute as HTML-escaped JSON, which `src/formext/panelProps.ts` parses. The fragment is
rendered on every document open, so fetching those lists would cost three round-trips on a pane the user
may never expand, and two of them have no endpoint.

`src/formext/openDocumentsDiff.ts` holds the handoff to `documents.html` - query string plus the
`<uuid>_additionalParams` localStorage entry. It is a verbatim port and must not drift; the viewer's
reading half of it (and of the widget's `?ids=`) is pinned by `test/widgetHandoff.test.tsx`.

## The documentation site

Quick Start, User Guide, Configuration and Velocity API are the markdown files at the repository
root, rendered as one documentation site: a sidebar, a search, a breadcrumb, prev/next and an "on this
page" rail. The components are RSP's (`DocsProvider`, `DocPage`, `DocLinkInterceptor`, `createAdminNav`);
this app supplies only its data.

- **The manifest** is [`src/docs/docs.config.json`](src/docs/docs.config.json): one entry per article, in
  reading order - the sidebar and prev/next follow it. Each `id` is the feature id, the basename of the
  rendered `<id>.html` and the `source` markdown file. [`src/features.tsx`](src/features.tsx) builds one
  `DocPage` feature per entry, so adding an article is a manifest entry, its markdown and its
  markdown2html execution in the pom; nothing in `src/` changes.
- **The articles** are rendered by the Maven build (markdown2html, in `generate-sources`) into
  `src/main/resources/webapp/diff-tool-app/html/`, and `DocPage` fetches `../../html/<id>.html` from
  there. `npm run dev` serves that same directory at `/html/` (a plugin in `vite.config.js`): nothing else in
  the dev server does, so without it every article would answer 404 and show its "not generated" message even
  after a Maven build. Their relative links stay relative: `DocLinkInterceptor` (wrapping the whole app in
  [`App.tsx`](src/App.tsx)) turns a `.md`/`.html` link to another article into a `?feature=` switch and opens
  any other relative link, e.g. `docs/openapi.json`, on GitHub.
- **Admin-shell sync.** A link that leaves the page's admin node (the About page, which is the README, linking
  to an article) switches Polarion's own node too, so its breadcrumb and left menu follow:
  [`src/services/adminNav.ts`](src/services/adminNav.ts) maps each feature to its node, and
  [`src/main.tsx`](src/main.tsx) resumes the stashed target before the first render.
- **The search index** `src/docs/search-index.json` is a build artifact and is **not committed**.
  [`scripts/build-docs-index.mjs`](scripts/build-docs-index.mjs) builds it from the rendered articles, one
  record per h2/h3 with the heading id the article carries, before every build (`prebuild`, where a missing
  article fails the build), dev server (`predev`, `predev:e2e`), typecheck (`pretypecheck`) and test run
  (Vitest `globalSetup`). `scripts/docker-test.mjs` mounts the rendered articles into its container, so the
  Docker suite - and with it CI - indexes them too. Without rendered articles it writes an empty index, and the
  search box is simply hidden - run the Maven build once to get the articles, and with them the search, into
  `npm run dev`.

## Getting started

```bash
npm install
npm run dev
```

To drive the app against a real Polarion, copy `.env.development.template` to
`.env.development.local` and fill in your user token. `VITE_BASE_URL` is only the dev-server proxy
target (see `vite.config.js`) - the app itself always issues same-origin requests. With
`VITE_BEARER_TOKEN` set, `useRemote` targets the token-authenticated `/rest/api` endpoints instead of
the session-authenticated `/rest/internal` ones.

Then open one of the pages with the parameters it expects, e.g.
<http://localhost:3000/documents?sourceProjectId=...>. Bare paths without the `.html` suffix work in
dev too (see the `extensionlessHtml` plugin in `vite.config.js`).

The documentation articles and their search come from the Maven build, see
[The documentation site](#the-documentation-site): the dev server serves the articles it rendered, and until
it has run once the article pages show their "not generated" message and there is no search box. After
editing a markdown file, render it again (a Maven build, or its markdown2html execution alone) and restart
`npm run dev` for the search to follow.

## Scripts

| Script                            |                                                                                           |
| --------------------------------- | ----------------------------------------------------------------------------------------- |
| `npm run dev`                     | dev server on port 3000, Polarion requests proxied to `VITE_BASE_URL`                     |
| `npm run dev:e2e`                 | dev server as the E2E suite runs it: loads `.env.e2e`, no proxy                           |
| `npm run build`                   | production build to `dist/app`, both Vite passes (copied into the extension jar by Maven) |
| `npm run typecheck`               | `tsc --noEmit`                                                                            |
| `npm run lint` / `lint:fix`       | ESLint, on RSP's shared config (with the `jsx-a11y` rules)                                |
| `npm run format` / `format:check` | Prettier (`**/*.{ts,tsx,css,html}`)                                                       |
| `npm run e2e`                     | Playwright E2E suite (interactive)                                                        |
| `npm run e2e:headless`            | Playwright E2E suite (list reporter)                                                      |

Maven runs **both** JS suites in the `test` phase - Vitest (dockerized, with the coverage gate) and then
the Playwright E2E suite, as it did before the React migration. The browser binaries are not downloaded
by the build, so run `npx playwright install` once in `ui/` (or build with `-Dui.playwright.install -Dui.playwright.installArgs=--with-deps`, or
`-Dui.tests.e2e.skip=true` to leave the suite out).

## Testing

Two layers, deliberately:

- **`test/`** - Vitest in **browser mode** (real Chromium via Playwright), the same setup as
  `react-sbb-polarion` and the other migrated extensions. Components render against real CSS and
  layout; REST is mocked at the global `fetch` boundary (`test/mockFetch.ts`), so no Polarion is
  needed. Visual references live in `test/expected/<Component>/` and **must** be generated inside the
  pinned Playwright Docker image (`npm run test:update:docker`) so any dev machine and Linux CI
  produce identical pixels. Each page's own test file also has an `accessibility` block that scans its
  states with axe-core (`pageViolations()` from `@sbb-polarion/react-sbb-polarion/testing`; the panels
  through their shadow host with `a11yViolations()`). HTML the server renders into the viewer is left out
  (`SERVER_RENDERED` in `test/viewerHarness.tsx`).
- **`e2e/`** - the Playwright end-to-end suite for the diff/merge viewer and the two picker topics: 12
  specs across chromium/firefox/webkit, driving the real dev server with every REST call stubbed from
  `e2e/fixtures/` (`topics-pickers.spec.js` stubs its four responses inline).

| Script                         |                                                                                                   |
| ------------------------------ | ------------------------------------------------------------------------------------------------- |
| `npm run test`                 | Vitest, host browser; the visual suites skip themselves outside the reference image               |
| `npm run test:watch`           | Vitest in watch mode                                                                              |
| `npm run test:docker`          | Vitest in the pinned Playwright image (authoritative for visuals)                                 |
| `npm run test:update:docker`   | regenerate visual references (Docker only)                                                        |
| `npm run test:coverage`        | behaviour-only coverage + the 80% gate                                                            |
| `npm run test:coverage:full`   | full suite coverage                                                                               |
| `npm run test:coverage:docker` | **the canonical run** - the full suite + the gate in the image, what Maven's `test` phase invokes |

**Pixel references are Docker-only.** The committed screenshots are locked to the pinned Playwright
image, so `scripts/docker-test.mjs` marks that container with `PIXEL_REFERENCES=1`, `vitest.config.ts`
turns it into the `__PIXEL_REFERENCES__` constant, and every visual suite is
`describe.skipIf(!__PIXEL_REFERENCES__)`. Off Docker they skip instead of failing on the host's font
metrics - which shift both the antialiasing and the rendered element height, i.e. a red run that says
nothing about the code. Inside the image every screenshot is still enforced.

**Coverage gate.** 80% on statements/branches/functions/lines over `src/**` minus the annotated
`coverage.exclude` list in `vitest.config.ts`. The diff/merge viewer is deliberately on that list: it
came over unchanged from the Next.js app and its regression net is `e2e/`. **A new file is gated unless
someone excludes it there**, and viewer entries leave the list as those files are converted to
TypeScript.

Maven runs the Vitest suite (dockerized) in the `test` phase. Useful flags:

| Flag                    |                                                                                                        |
| ----------------------- | ------------------------------------------------------------------------------------------------------ |
| `-Dui.tests.skip=true`    | skip both JS suites. CI does NOT skip Vitest: it runs it in the Maven build                            |
| `-Dui.tests.e2e.skip=true` | skip only the Playwright suite - what CI's Maven build passes, since its `e2e` job runs it per browser |
| `-Dui.tests.withoutDocker` | Run the tests natively (`npm run test:coverage:full`) instead of the Docker image. Needs the Playwright browser on the host (see `-Dui.playwright.install`). |
| `-Dui.tests.npmExtraArgs="-- --exclude **/*.visual.test.tsx"` | Exclude the pixel-based visual-regression tests (`*.visual.test.tsx`), which only reproduce inside the Docker image. Only useful together with `-Dui.tests.withoutDocker`. |
| `-Dui.playwright.install` | Install the Chromium browser binary before the tests. The host must already provide Chromium's system libraries. On a Debian/Ubuntu host with root, add `-Dui.playwright.installArgs=--with-deps` to install them too. |

## Layout

```
index.html topics.html documents.html collections.html workitems.html   HTML entries
src/entries/     one module per HTML entry: mounts the React tree
src/pages/       the page component behind each entry
src/components/  the diff/merge UI
src/services/    REST access (useRemote), diff/merge orchestration, PDF export
src/router/      navigation.ts - the useSearchParams/usePathname/useRouter shim
src/admin/       the RSP admin pages (pages/, components/, dev/ scaffolding)
src/topics/      the navigation topics: the ?topic=<id> registry, the two pickers, their table, the batch PDF export
src/embed/       the viewer embedded for the batch PDF export: URL options and the postMessage contract
src/formext/     the three Document Properties panels, their shared row layout and their entry points
src/features.tsx the ?feature=<id> registry, ids matching hivemodule.xml
src/styles/      globals.css
test/            Vitest component + visual tests
e2e/             Playwright specs + JSON fixtures
```

New code is written in TypeScript. The diff/merge viewer is still plain JS (`allowJs` is on,
`checkJs` is off) and is covered end-to-end by the Playwright suite in `e2e/`; files come under type
checking as they are converted.
