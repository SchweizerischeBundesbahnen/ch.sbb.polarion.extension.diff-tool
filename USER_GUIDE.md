# User Guide

How to compare, copy and merge with the Diff Tool. The forms and navigation nodes used below have to be enabled in
the project first, see [Configuration](CONFIGURATION.md).

## Documents diffing
1. Open a document in Polarion.
2. In the toolbar choose Show Sidebar ➙ Document Properties ➙ Documents Comparison.
3. Choose another document and desired options and click `Compare`.
4. Another tab will be opened in browser listing documents differences. Later you can select certain differences and merge them from left to right document.

## Document copy creation
1. Open a document in Polarion.
2. In the toolbar choose Show Sidebar ➙ Document Properties ➙ Documents Copy.
3. Choose destination of target document, desired options and click `Create Document`.
4. When document is created you will see success message with a link to it.

## Chapter merge
1. Open the document into which content should be placed.
2. In the toolbar choose Show Sidebar ➙ Document Properties ➙ Documents Merge.
3. Choose the source document and enter the outline number of the chapter to be merged, eg. `2.1.1`.
4. Choose the copy mode: `copy` creates new work items, `move` moves work items and copies headings.
5. Enter the outline number of the chapter of the current document which is used as an anchor, eg. `3.1`.
6. Choose the insert mode: `under` places the content directly under the anchor chapter, `after` makes it a new
   chapter of the same level. Heading levels and outline numbers are adjusted accordingly, so anchor chapter `3.1`
   with insert mode `after` and source chapter `2` results in chapter `3.2`.
7. Click `Merge Chapter`. A dialog states what the merge will do and waits to be confirmed.
8. Confirm. The merge runs in the background, and the dialog it was confirmed in shows what it is doing. It cannot
   be closed while the merge runs.
9. When the merge has finished, the same dialog states what it did. Closing it reloads the document if the merge
   changed it.

> [!NOTE]
> A copied work item is never linked to the work item it was copied from. A work item cannot change its project, so in
> `move` mode a work item of another project is referenced in the target document and removed from the source one.

## Work items diffing
1. In Polarion navigation tree choose Diff Tool ➙ Multiple Work Items.
2. Choose target project, link role by which items to be linked, then select work items from table below to be compared, preliminary filtering them to show ones you need.
3. Finally, click Compare button.
4. Another tab will be opened in browser listing selected work items differences. Later you can select certain differences and merge them from left to right Work Item.

## Collections diffing
1. In Polarion navigation tree choose Diff Tool ➙ Collections.
2. You will see 2 tables listing collections. Left one is displaying collections from current project, right one is displaying collections from project selected in dropdown Target project.
3. Select one collection from left table and one collection from right table, preliminary filtering them to show ones you need.
4. Choose link role by which work items to be linked, WorkItems configuration and Fields configuration, then click Compare button.
5. Another tab will be opened in browser listing documents differences. One pair of documents is shown at a time: choose another document of the collections in side pane, in the `Source documents` list. Each document is compared in the revision its collection holds it in, or in HEAD if the collection does not fix one. Later you can select certain differences and merge them from left to right document. Merging is possible only into a document in HEAD.

## Batch PDF export of documents diffs
Export the diffs of several document pairs to PDF at once, one file per pair.

1. In Polarion navigation tree choose Diff Tool ➙ Documents diff to PDF.
2. Choose the target project.
3. Select the documents of the current project in the table below. The selection is kept across pages and queries.
4. Check the `Target document` column. Each document is paired with the document of the same space and name in the
   target project. Click ✎ to pick another target document.
5. Optionally choose a source and a target revision for each pair. `HEAD` is the latest revision.
6. In `Export options`, choose what to compare. To compare work items or the content between them, also choose the
   link role. Choose the diff configuration for `Workitems` and `Content`. For `Fields`, choose the fields
   configuration instead. `Layout` uses neither. Optionally change
   the diff view, the paper size and the orientation.
7. Click `Export diffs to PDF`.

A dialog lists the pairs and shows the progress of each one:
- The diff of a pair is loaded in the background, as the diff view shows it.
- The diff is converted to PDF, and the file is downloaded.
- A pair which fails shows its error. The export continues with the next pair.

Click `Stop` to interrupt the current pair and stop the export. Its PDF is not downloaded.

> [!NOTE]
> The browser can ask once to allow the download of multiple files. Allow it, or only the first PDF is saved.
> The PDF export needs the [PDF-Exporter](https://github.com/SchweizerischeBundesbahnen/ch.sbb.polarion.extension.pdf-exporter) extension.

A document compared with an earlier revision of itself needs no link role:
choose the current project as the target project and set a source or a target revision.

## Diff views
The diff view shows the differences in one of two views:
- `Side by side`: the source on the left, the target on the right. This is the default.
- `Unified`: one column. Removed content is red, added content is green.

To change the view, select it in `Diff view` in the control pane.
A change of the view keeps the selection and loads nothing again.
The unified view is kept in the page URL as `diffView=unified`, so a reload or a shared link keeps it.

In the unified view, each work item has one header row: its source title, the source ID and the target ID.
Tags on the header row give more information:
- `Only in source`: the work item is not in the target. A merge creates it there.
- `Only in target`: the work item is not in the source. A merge deletes it there.
- `Referenced`: the work item is referenced in its document.

A moved work item is shown at two positions:
- At its source position, with its differences and the tag `Moved to <outline number>`.
- At its target position, as a slim line with the tag `Moved from <outline number>`.

Click the tag to go to the other position.
The side by side view marks the same positions with `moved from` and `moved to`.

## Merging differences
1. In the diff view, select the checkboxes of the differences to merge, or select `Select all`.
2. Click `Merge into target`. The toolbar shows how many items are selected.
3. Read the confirmation dialog and click `Merge`.

A merge always goes from the source into the target.
`Merge into target` is disabled if the target is not the HEAD revision, or if you are not authorized to merge.

If the merge creates work items in the target, the confirmation dialog asks for the link role direction:
- `Direct`: each created work item links to its source work item.
- `Reverse`: each source work item links to the work item created from it.

### Document fields
The `Fields` comparison compares the custom fields of the two documents.

- Only the fields listed in the chosen fields diff configuration are compared and merged.
- A configuration with no field listed compares nothing. The `Default` configuration lists no field until an
  administrator saves one.
- Choose the configuration in the `Fields configuration` field of the Documents Comparison form or of the Collections page.
- Change it later in the configuration pane of the diff view.
- The configuration is read from the project of the left document.

## Document layouts
A document stores a layout for each work item type (Document ➙ Work Item Presentation).
To compare the layouts of two documents, select `Layout` in `Compare` in the control pane.
Layout mode also works for the documents of two collections.

The layouts are paired by work item type, in the order of both documents.
A layout of the target only is shown after the layout before it in the target.
For each pair, the diff view shows:
- `Layout properties`:
  - `Label`: the name of the layout.
  - `Content`: what the document shows of a work item, for example its title or its description.
  - `Fields at end as table`: whether the fields at the end are shown as a table.
  - `Hidden` and `No page breaks`: the options of the same name in Work Item Presentation.
- `Fields at start`, `Fields at end` and `Fields in sidebar`: the fields of each list, in their order.

A field row shows the field name and ID, for example `Status (status)`.
It also shows how the field is rendered and which link roles it shows, if these are set.

The fields of a list are compared by field, not by position.
Each side numbers the fields of its own list.
A field is:
- Shown on both sides without a checkbox, if both layouts have it in the same order and render it the same way.
- Changed in the target by a merge, if both layouts have it but render it differently.
- Added to the target by a merge, if only the source has it.
- Removed from the target by a merge, if only the target has it.
- Moved in the target by a merge, if both layouts have it in another order.

A moved field is shown at two positions: where the source has it and where the target has it.
Each position tells where the other one is, for example `moved to position 4` and `moved from position 2`.
Both positions share one checkbox.
A field can also move between `Fields at start` and `Fields at end`.
If the moved field is also rendered differently, the merge changes that too.

A merge changes only the selected fields.
An added or moved field goes after the field before it in the source list.
With all differences selected, the lists of the target become equal to those of the source.

A layout of one document only has one checkbox in its header.
A merge creates it in the target document, or deletes it from the target document.
A created layout also allows its work item type in the target document.
A layout which work items of the target document use is not deleted, and the merge report warns about it.
Polarion keeps such a layout in Work Item Presentation too.

The merge changes only the target document, never the project configuration.
It is refused if the source or the target document changed after the diff was loaded.
It is also refused if your Polarion permissions do not let you manage the target document.
The merge report warns about link roles which the target project does not have.

## Diff colors
The diff view shows removed content in red and added content in green.
To swap the two colors, select `Swap diff colors` in the control pane.
The choice is kept in the page URL as `swapColors=true`, so a reload or a shared link keeps it.
