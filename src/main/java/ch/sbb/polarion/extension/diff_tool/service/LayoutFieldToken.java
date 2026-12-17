package ch.sbb.polarion.extension.diff_tool.service;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * One field entry of a work item layout, parsed the way Polarion parses it (2612, {@code JSModuleRenderingLayout}).
 * <p>
 * Grammar: {@code <fieldId>[:no-structure | :{role1;role2}][ as <renderType>]}. The render type sets how a field is shown
 * (e.g. {@code image-text} for an enum as icon and text). The link roles and {@code no-structure} filter the work items
 * shown by {@code linkedWorkItems}.
 * <p>
 * This class only reads entries. A merge writes the entry of the source layout as it is, so nothing has to be serialized.
 * <p>
 * The render type {@value #LINKED_WORK_ITEM_IN_DOCUMENT} is read as no render type. The Work Item Presentation dialog
 * does not offer it, and Polarion applies it to {@code linkedWorkItems} by itself when the fields at the end are a table.
 */
public record LayoutFieldToken(@NotNull String token, @NotNull String fieldId, @Nullable String renderType,
                               @Nullable Set<String> linkRoles, boolean noStructure) {

    /** Separates the entries of a field list. A list of link roles uses {@link #LINK_ROLES_SEPARATOR}, so it is never split. */
    public static final String FIELDS_SEPARATOR = ",";
    private static final String AS = " as ";
    private static final String NO_STRUCTURE = ":no-structure";
    private static final String LINK_ROLES_SEPARATOR = ";";
    static final String LINKED_WORK_ITEM_IN_DOCUMENT = "linked-workitem-in-document";

    /**
     * @return the entries of a field list in their order, empty entries skipped
     */
    public static @NotNull List<LayoutFieldToken> parseList(@Nullable String fields) {
        if (fields == null || fields.isBlank()) {
            return List.of();
        }
        List<LayoutFieldToken> tokens = new ArrayList<>();
        for (String entry : fields.split(FIELDS_SEPARATOR)) {
            LayoutFieldToken token = parse(entry);
            if (token != null) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /**
     * @return the parsed entry, null for a blank one
     */
    public static @Nullable LayoutFieldToken parse(@Nullable String entry) {
        String token = entry == null ? "" : entry.trim();
        if (token.isEmpty()) {
            return null;
        }

        String head = token;
        String renderType = null;
        int asIndex = token.indexOf(AS);
        if (asIndex >= 0) {
            head = token.substring(0, asIndex);
            String type = token.substring(asIndex + AS.length()).trim().toLowerCase(Locale.ROOT);
            renderType = type.isEmpty() || LINKED_WORK_ITEM_IN_DOCUMENT.equals(type) ? null : type;
        }

        Set<String> linkRoles = null;
        int rolesStart = head.indexOf('{');
        if (rolesStart >= 0) {
            int rolesEnd = head.indexOf('}', rolesStart);
            linkRoles = parseLinkRoles(head.substring(rolesStart + 1, rolesEnd < 0 ? head.length() : rolesEnd));
            head = head.substring(0, rolesStart);
        }

        head = head.trim();
        boolean noStructure = head.endsWith(NO_STRUCTURE);
        if (noStructure) {
            head = head.substring(0, head.length() - NO_STRUCTURE.length());
        }
        while (head.endsWith(":")) {
            head = head.substring(0, head.length() - 1);
        }
        head = head.trim();
        int spaceIndex = head.indexOf(' ');
        String fieldId = spaceIndex < 0 ? head : head.substring(0, spaceIndex);

        return new LayoutFieldToken(token, fieldId, renderType, linkRoles, noStructure);
    }

    /**
     * An empty list of link roles is no filter: Polarion shows all of them then.
     */
    private static @Nullable Set<String> parseLinkRoles(@NotNull String roles) {
        Set<String> linkRoles = new LinkedHashSet<>();
        Arrays.stream(roles.split(LINK_ROLES_SEPARATOR)).map(String::trim).filter(role -> !role.isEmpty()).forEach(linkRoles::add);
        return linkRoles.isEmpty() ? null : Collections.unmodifiableSet(linkRoles);
    }

    /**
     * Two entries show a field the same way if they agree on the field, its render type and its link role filter.
     * The order of the link roles and the spelling of the entry do not matter.
     */
    public boolean rendersSameAs(@NotNull LayoutFieldToken other) {
        return fieldId.equals(other.fieldId)
                && Objects.equals(renderType, other.renderType)
                && Objects.equals(linkRoles, other.linkRoles)
                && noStructure == other.noStructure;
    }
}
