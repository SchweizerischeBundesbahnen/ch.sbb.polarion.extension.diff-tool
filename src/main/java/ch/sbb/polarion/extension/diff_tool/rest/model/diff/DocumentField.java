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
@Schema(description = "Custom field of documents")
public class DocumentField {
    @Schema(description = "ID of the field")
    private String key;

    @Schema(description = "Name of the field")
    private String name;

    @ArraySchema(arraySchema = @Schema(description = "Names of the document types which define the field; empty if all document types define it"))
    @Builder.Default
    private List<String> documentTypes = new ArrayList<>();
}
