package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "What to merge of the layouts of one work item type. If only one document has a layout for the type, "
        + "the whole layout is merged: it is created in or deleted from the target document, and the other values are ignored")
public class LayoutMergeSelection {

    @Schema(description = "The ID of the work item type")
    private String typeId;

    @Schema(description = "Indicates that the label is to be merged")
    private boolean label;

    @Schema(description = "Indicates that the layouter is to be merged")
    private boolean layouter;

    @Schema(description = "Indicates that 'fieldsAtEndAsTable' is to be merged")
    private boolean fieldsAtEndAsTable;

    @Schema(description = "Indicates that 'hidden' is to be merged")
    private boolean hidden;

    @Schema(description = "Indicates that 'noPageBreak' is to be merged")
    private boolean noPageBreak;

    @ArraySchema(arraySchema = @Schema(description = "Keys of the field differences to be merged, as the diff returned them, e.g. 'fieldsAtEnd/status'"),
            schema = @Schema(implementation = String.class))
    @Builder.Default
    private List<String> fields = new ArrayList<>();
}
