package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "How an entry of a work item layout differs between the source (left) and the target (right) document")
public enum LayoutDiffStatus {
    @Schema(description = "Equal in both documents")
    SAME,
    @Schema(description = "Present in the source document only")
    ADDED,
    @Schema(description = "Present in the target document only")
    REMOVED,
    @Schema(description = "Present in both documents, with different values")
    MODIFIED,
    @Schema(description = "A field present in both documents, at another place; its entry may differ too")
    MOVED;

    public static LayoutDiffStatus of(Object left, Object right, boolean equal) {
        if (left == null) {
            return right == null ? SAME : REMOVED;
        }
        if (right == null) {
            return ADDED;
        }
        return equal ? SAME : MODIFIED;
    }
}
