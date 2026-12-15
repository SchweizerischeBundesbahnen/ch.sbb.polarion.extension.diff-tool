package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@Schema(description = "Represents the difference between the work item layouts of two documents")
public class DocumentsLayoutDiff {

    @Schema(description = "The left document in the comparison", implementation = Document.class)
    private Document leftDocument;

    @Schema(description = "The right document in the comparison", implementation = Document.class)
    private Document rightDocument;

    @ArraySchema(arraySchema = @Schema(description = "The layouts of both documents, paired by work item type"), schema = @Schema(implementation = LayoutsPair.class))
    private List<LayoutsPair> pairedLayouts;
}
