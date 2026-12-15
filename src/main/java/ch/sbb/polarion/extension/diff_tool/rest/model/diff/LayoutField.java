package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "A field entry of a work item layout, e.g. 'linkedWorkItems:{relates_to} as linked-workitem-in-document'")
public class LayoutField {

    @Schema(description = "The entry as the layout stores it, trimmed")
    private String token;

    @Schema(description = "The ID of the field")
    private String fieldId;

    @Schema(description = "The name of the field, null if it cannot be resolved")
    private String name;

    @Schema(description = "The render style after ' as ', e.g. 'image-text'; null for the default style")
    private String renderType;

    @Schema(description = "The link roles shown for 'linkedWorkItems'; null means all of them")
    private Set<String> linkRoles;

    @Schema(description = "Indicates that 'linkedWorkItems' is shown without the document structure link")
    private boolean noStructure;
}
