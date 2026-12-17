package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import org.jetbrains.annotations.NotNull;

/**
 * Merge context of the work item layouts of two documents. A report entry names the work item type it is about.
 */
public class DocumentsLayoutMergeContext extends DocumentsFieldsMergeContext {

    public DocumentsLayoutMergeContext(@NotNull MergeDirection direction, DocumentIdentifier leftDocument, DocumentIdentifier rightDocument) {
        super(direction, leftDocument, rightDocument);
    }
}
