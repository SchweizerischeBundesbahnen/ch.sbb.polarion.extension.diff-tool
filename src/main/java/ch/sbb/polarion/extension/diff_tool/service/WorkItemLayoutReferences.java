package ch.sbb.polarion.extension.diff_tool.service;

import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The references from the work items of a document page to the document's rendering layouts.
 * <p>
 * A work item names its layout by the layout's position in {@code IModule.getRenderingLayouts()}, in the
 * {@code layout} parameter of its anchor, eg. {@code <div id="polarion_wiki macro name=module-workitem;params=id=EL-1|layout=2">}.
 * An anchor without that parameter refers to the first layout. Polarion reads and writes the parameter the same way
 * ({@code Module.getWorkItemLayout}, {@code ModulePageModifier.updateWorkItemLayout}), but parses the whole page for
 * every work item, so the page is handled here in one pass.
 */
final class WorkItemLayoutReferences {

    private static final Pattern ANCHOR = Pattern.compile(
            "<(?<tag>[a-zA-Z][a-zA-Z0-9]*)\\s[^>]*?id=(?<quote>[\"'])polarion_wiki macro name=module-workitem;params=(?<params>[^\"']*)\\k<quote>");
    private static final Pattern LAYOUT_PARAMETER = Pattern.compile("(?<=^|\\|)layout=(?<index>\\d{1,9})(?=\\||$)");
    private static final Pattern HEADING_TAG = Pattern.compile("[hH][1-6]");

    private WorkItemLayoutReferences() {
    }

    /**
     * Positions of the layouts which work items of the page use. Headings are left out: the Work Item Presentation
     * dialog of Polarion does not count them either when it decides whether a layout may be removed.
     */
    static @NotNull Set<Integer> usedLayouts(@NotNull String page) {
        Set<Integer> used = new HashSet<>();
        Matcher anchor = ANCHOR.matcher(page);
        while (anchor.find()) {
            if (!HEADING_TAG.matcher(anchor.group("tag")).matches()) {
                Matcher layout = LAYOUT_PARAMETER.matcher(anchor.group("params"));
                used.add(layout.find() ? Integer.parseInt(layout.group("index")) : 0);
            }
        }
        return used;
    }

    /**
     * The page as it has to be once the layout at {@code removedPosition} is removed: every reference to a layout
     * after it moves one position up, so that it still names the same layout.
     */
    static @NotNull String afterLayoutRemoved(@NotNull String page, int removedPosition) {
        Matcher anchor = ANCHOR.matcher(page);
        StringBuilder result = new StringBuilder();
        while (anchor.find()) {
            String params = anchor.group("params");
            Matcher layout = LAYOUT_PARAMETER.matcher(params);
            if (layout.find() && Integer.parseInt(layout.group("index")) > removedPosition) {
                String shiftedParams = layout.replaceFirst("layout=" + (Integer.parseInt(layout.group("index")) - 1));
                String shiftedAnchor = page.substring(anchor.start(), anchor.start("params")) + shiftedParams + page.substring(anchor.end("params"), anchor.end());
                anchor.appendReplacement(result, Matcher.quoteReplacement(shiftedAnchor));
            }
        }
        anchor.appendTail(result);
        return result.toString();
    }
}
