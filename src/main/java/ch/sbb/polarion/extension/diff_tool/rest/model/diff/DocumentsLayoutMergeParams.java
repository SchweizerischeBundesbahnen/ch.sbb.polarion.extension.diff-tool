package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Schema(description = "Documents layout merge input data")
public class DocumentsLayoutMergeParams {

    @Schema(description = "Identifier for the left document, with the 'moduleXmlRevision' the diff was made of", implementation = DocumentIdentifier.class)
    private DocumentIdentifier leftDocument;

    @Schema(description = "Identifier for the right document, with the 'moduleXmlRevision' the diff was made of", implementation = DocumentIdentifier.class)
    private DocumentIdentifier rightDocument;

    @Schema(description = "The direction of the merge operation", implementation = MergeDirection.class)
    private MergeDirection mergeDirection;

    @ArraySchema(arraySchema = @Schema(description = "What to merge, per work item type"), schema = @Schema(implementation = LayoutMergeSelection.class))
    private List<LayoutMergeSelection> layouts;
}
