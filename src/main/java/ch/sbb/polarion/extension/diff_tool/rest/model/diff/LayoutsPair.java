package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "The layouts of one work item type in two documents")
public class LayoutsPair {

    @Schema(description = "The ID of the work item type")
    private String typeId;

    @Schema(description = "The name of the work item type, its ID if the name cannot be resolved")
    private String typeName;

    @Schema(description = "Indicates that the source (left) document has a layout for this type")
    private boolean leftPresent;

    @Schema(description = "Indicates that the target (right) document has a layout for this type")
    private boolean rightPresent;

    @Schema(description = "The label of the layout", implementation = LayoutValuePair.class)
    private LayoutValuePair label;

    @Schema(description = "The layouter, e.g. 'paragraph' or 'section'", implementation = LayoutValuePair.class)
    private LayoutValuePair layouter;

    @Schema(description = "Whether the fields at the end are shown as a table ('true' or 'false')", implementation = LayoutValuePair.class)
    private LayoutValuePair fieldsAtEndAsTable;

    @Schema(description = "The 'hidden' option of the layout ('true' or 'false')", implementation = LayoutValuePair.class)
    private LayoutValuePair hidden;

    @Schema(description = "The 'noPageBreak' option of the layout ('true' or 'false')", implementation = LayoutValuePair.class)
    private LayoutValuePair noPageBreak;

    @Schema(description = "The fields shown at the start, matched by position")
    private List<LayoutFieldPair> fieldsAtStart;

    @Schema(description = "The fields shown at the end, matched by position")
    private List<LayoutFieldPair> fieldsAtEnd;

    @Schema(description = "The fields shown in the work item sidebar, matched by position")
    private List<LayoutFieldPair> sidebarFields;
}
