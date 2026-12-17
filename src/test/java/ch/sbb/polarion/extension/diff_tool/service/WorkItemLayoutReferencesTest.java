package ch.sbb.polarion.extension.diff_tool.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkItemLayoutReferencesTest {

    @Test
    void testAWorkItemWithoutLayoutParameterUsesTheFirstLayout() {
        assertEquals(Set.of(0), WorkItemLayoutReferences.usedLayouts(workItem("params=id=EL-1")));
    }

    @Test
    void testTheLayoutParameterNamesThePosition() {
        String page = workItem("params=id=EL-1|layout=2") + workItem("params=id=EL-2|layout=4|external=true");

        assertEquals(Set.of(2, 4), WorkItemLayoutReferences.usedLayouts(page));
    }

    @Test
    void testHeadingsAndOtherElementsUseNoLayout() {
        String page = "<h2 id=\"polarion_wiki macro name=module-workitem;params=id=EL-1|layout=3\"></h2>"
                + "<p id=\"polarion_1\">layout=5</p>"
                + "<div id=\"polarion_wiki macro name=toc\"></div>";

        assertTrue(WorkItemLayoutReferences.usedLayouts(page).isEmpty());
    }

    @Test
    void testAnchorWithOtherAttributesAndSingleQuotes() {
        String page = "<div class='x' id='polarion_wiki macro name=module-workitem;params=id=EL-1|level=2|layout=1'></div>";

        assertEquals(Set.of(1), WorkItemLayoutReferences.usedLayouts(page));
    }

    @Test
    void testAParameterWhichOnlyEndsWithLayoutIsNoLayout() {
        assertEquals(Set.of(0), WorkItemLayoutReferences.usedLayouts(workItem("params=id=EL-1|xlayout=3")));
    }

    @Test
    void testALayoutPositionPolarionCannotReadNamesTheFirstLayout() {
        String page = workItem("params=id=EL-1|layout=99999999999");

        assertEquals(Set.of(0), WorkItemLayoutReferences.usedLayouts(page));
        assertEquals(page, WorkItemLayoutReferences.afterLayoutRemoved(page, 0));
    }

    @Test
    void testOnlyReferencesAfterTheRemovedLayoutMove() {
        String page = "<p>text</p>" + workItem("params=id=EL-1") + workItem("params=id=EL-2|layout=1")
                + workItem("params=id=EL-3|layout=2|external=true") + "<p>layout=7</p>"
                + "<h1 id=\"polarion_wiki macro name=module-workitem;params=id=EL-4|layout=3\"></h1>";

        String expected = "<p>text</p>" + workItem("params=id=EL-1") + workItem("params=id=EL-2|layout=1")
                + workItem("params=id=EL-3|layout=1|external=true") + "<p>layout=7</p>"
                + "<h1 id=\"polarion_wiki macro name=module-workitem;params=id=EL-4|layout=2\"></h1>";
        assertEquals(expected, WorkItemLayoutReferences.afterLayoutRemoved(page, 1));
    }

    @Test
    void testAPageWithoutReferencesAfterTheRemovedLayoutStaysAsItIs() {
        String page = "<p>$ and \\ stay</p>" + workItem("params=id=EL-1|layout=0");

        assertEquals(page, WorkItemLayoutReferences.afterLayoutRemoved(page, 0));
    }

    private static String workItem(String params) {
        return "<div id=\"polarion_wiki macro name=module-workitem;" + params + "\"></div>";
    }
}
