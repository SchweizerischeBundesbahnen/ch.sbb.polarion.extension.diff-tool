package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.CollectionsDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.CollectionsDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.ContentBlockDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentContentAnchor;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentContentAnchorsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsCollection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsContentDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsFieldsDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsFieldsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeMoveDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.Project;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItem;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPairDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPairs;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPairsParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.FieldsDiffModel;
import ch.sbb.polarion.extension.diff_tool.service.handler.DiffContext;
import ch.sbb.polarion.extension.diff_tool.service.handler.impl.ImageHandler;
import ch.sbb.polarion.extension.diff_tool.util.DiffToolUtils;
import ch.sbb.polarion.extension.diff_tool.util.OutlineNumberComparator;
import ch.sbb.polarion.extension.diff_tool.util.TestUtils;
import ch.sbb.polarion.extension.generic.exception.ObjectNotFoundException;
import ch.sbb.polarion.extension.generic.fields.model.FieldMetadata;
import ch.sbb.polarion.extension.generic.settings.NamedSettings;
import com.polarion.alm.projects.model.IProject;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.alm.tracker.model.baselinecollection.IBaselineCollection;
import com.polarion.alm.tracker.model.baselinecollection.IBaselineCollectionElement;
import com.polarion.core.util.types.Text;
import com.polarion.platform.persistence.IDataService;
import com.polarion.platform.persistence.IEnumOption;
import com.polarion.platform.persistence.model.IRevision;
import com.polarion.platform.persistence.model.ITypedList;
import com.polarion.subterra.base.data.identification.IContextId;
import com.polarion.subterra.base.data.model.ICustomField;
import com.polarion.subterra.base.data.model.IEnumType;
import com.polarion.subterra.base.location.ILocation;
import lombok.SneakyThrows;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DiffServiceTest {

    @Mock
    private PolarionService polarionService;

    private DiffService diffService;

    @BeforeEach
    void init() {
        TestUtils.mockWorkItemsDiffSettings();
        diffService = new DiffService(polarionService);
    }

    @AfterEach
    void teardown() {
        TestUtils.clearSettings();
    }

    @Test
    @SneakyThrows
    void testAddDiffClassToImages() {
        try (InputStream isUnprocessedHtml = this.getClass().getResourceAsStream("/imageSpansUnprocessed.html");
             InputStream isExpectedResultHtml = this.getClass().getResourceAsStream("/imageSpansExpectedResult.html")) {

            String unprocessedHtml = new String(Objects.requireNonNull(isUnprocessedHtml).readAllBytes(), StandardCharsets.UTF_8);

            String processedHtml = new ImageHandler().postProcess(unprocessedHtml, new DiffContext(null, null, "", WorkItemsPairDiffParams.builder().build(), polarionService));
            String expectedHtml = new String(Objects.requireNonNull(isExpectedResultHtml).readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(expectedHtml, processedHtml);
        }
    }

    @Test
    @SneakyThrows
    void testBrRendering() {
        try (InputStream isUnprocessedHtml = this.getClass().getResourceAsStream("/brRendering.html");
             InputStream isExpectedResultHtml = this.getClass().getResourceAsStream("/brRenderingResult.html")) {

            String unprocessedHtml = new String(Objects.requireNonNull(isUnprocessedHtml).readAllBytes(), StandardCharsets.UTF_8);

            String processedHtml = DiffToolUtils.computeDiff(Pair.of(unprocessedHtml, ""));
            assertNotNull(processedHtml);
            String expectedHtml = new String(Objects.requireNonNull(isExpectedResultHtml).readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(expectedHtml, processedHtml);
        }
    }

    @Test
    void testNotEqualButSameVisuallyFields() {
        WorkItem workItemA = mock(WorkItem.class);
        WorkItem workItemB = mock(WorkItem.class);
        WorkItem.Field fieldA = WorkItem.Field.builder()
                .value(new Object())
                .html("<div>same html in both cases</div>")
                .build();
        WorkItem.Field fieldB = WorkItem.Field.builder()
                .value(new Object())
                .html("<div>same html in both cases</div>")
                .build();
        when(workItemA.getField("testField")).thenReturn(fieldA);
        when(workItemB.getField("testField")).thenReturn(fieldB);
        when(workItemA.getProjectId()).thenReturn("someProject");
        when(workItemB.getProjectId()).thenReturn("someProject");

        diffService.fillHtmlDiffs(WorkItemsPair.builder().leftWorkItem(workItemA).rightWorkItem(workItemB).build(), Set.of("testField"), WorkItemsPairDiffParams.builder().build());

        assertNull(fieldA.getHtmlDiff());
        assertNull(fieldB.getHtmlDiff());
    }

    @Test
    void testGetMoveDirection() {
        OutlineNumberComparator outlineNumberComparator = new OutlineNumberComparator();

        IWorkItem leftWorkItemMock = mock(IWorkItem.class);
        IWorkItem rightWorkItemMock = mock(IWorkItem.class);

        WorkItem leftWorkItem = WorkItem.of(leftWorkItemMock, "1", false, false);
        WorkItem rightWorkItem = WorkItem.of(rightWorkItemMock, "1", false, false);
        WorkItemsPair workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        MergeMoveDirection mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), null, null, outlineNumberComparator);

        assertNull(mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), null, null, outlineNumberComparator);

        assertEquals(MergeMoveDirection.DOWN, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "2", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), null, null, outlineNumberComparator);

        assertEquals(MergeMoveDirection.UP, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1.1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), "1", null, outlineNumberComparator);

        assertEquals(MergeMoveDirection.DOWN, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "2", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "1.1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), null, "1", outlineNumberComparator);

        assertEquals(MergeMoveDirection.UP, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1.1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2.1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), "1", "2", outlineNumberComparator);

        assertEquals(MergeMoveDirection.DOWN, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "2.1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "1.1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(), "2", "1", outlineNumberComparator);

        assertEquals(MergeMoveDirection.UP, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1.1-1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2.1-1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();

        WorkItem pairedLeftWorkItem = WorkItem.of(leftWorkItemMock, "1.1", false, false);
        WorkItem pairedRightWorkItem = WorkItem.of(rightWorkItemMock, "2.1", false, false);
        WorkItemsPair pairedWorkItemsPair = WorkItemsPair.builder().leftWorkItem(pairedLeftWorkItem).rightWorkItem(pairedRightWorkItem).build();

        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(pairedWorkItemsPair), "1.1", "2.1", outlineNumberComparator);
        assertNull(mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1.1-1", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2.1-2", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();

        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(pairedWorkItemsPair), "1.1", "2.1", outlineNumberComparator);
        assertEquals(MergeMoveDirection.DOWN, mergeMoveDirection);

        leftWorkItem = WorkItem.of(leftWorkItemMock, "1.1-2", false, false);
        rightWorkItem = WorkItem.of(rightWorkItemMock, "2.1-1", false, false);
        workItemsPair = WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();

        mergeMoveDirection = diffService.getMoveDirection(workItemsPair, List.of(pairedWorkItemsPair), "1.1", "2.1", outlineNumberComparator);
        assertEquals(MergeMoveDirection.UP, mergeMoveDirection);
    }

    @Test
    void testHandleMovedItems() {
        List<WorkItemsPair> pairedWorkItems = new ArrayList<>();
        pairedWorkItems.add(createPair("1", "1"));
        pairedWorkItems.add(createPair("1.1", "3.4"));
        pairedWorkItems.add(createPair("1.2", "1.1"));
        pairedWorkItems.add(createPair("1.2.1", "1.1.1"));
        pairedWorkItems.add(createPair("1.2.1-1", null));
        pairedWorkItems.add(createPair("2", "2"));
        pairedWorkItems.add(createPair("2.1", "3.3"));
        pairedWorkItems.add(createPair("2.1-1", "3.3-1"));
        pairedWorkItems.add(createPair("2.1.1", "2.1"));
        pairedWorkItems.add(createPair("2.1.1-1", "2.1-1"));
        pairedWorkItems.add(createPair("2.2", "2.2"));
        pairedWorkItems.add(createPair("2.2-1", "2.2-1"));
        pairedWorkItems.add(createPair("2.3", null));
        pairedWorkItems.add(createPair("2.4", "2.3"));
        pairedWorkItems.add(createPair("2.4-1", "2.3-1"));
        pairedWorkItems.add(createPair("2.5", "3"));
        pairedWorkItems.add(createPair("2.5-1", "3-1"));
        pairedWorkItems.add(createPair("2.6", "3.1"));
        pairedWorkItems.add(createPair("2.6-1", "3.1-1"));
        pairedWorkItems.add(createPair("2.7", "3.2"));
        pairedWorkItems.add(createPair("2.7-1", "3.2-1"));
        pairedWorkItems.add(createPair("2.8", "2.4"));
        pairedWorkItems.add(createPair("2.8-1", "2.4-1"));
        pairedWorkItems.add(createPair("2.9", "1.1.2"));
        pairedWorkItems.add(createPair("2.9-1", "1.1.2-1"));
        pairedWorkItems.add(createPair("2.10", null));
        pairedWorkItems.add(createPair(null, "3.5"));

        List<WorkItemsPair> movedItemsHandled = diffService.handleMovedItems(pairedWorkItems);

        List<WorkItemsPair> expectedResult = new ArrayList<>();
        expectedResult.add(createPair("1", "1"));
        expectedResult.add(createPair(createWorkItem("1.1", "3.4", MergeMoveDirection.DOWN), createWorkItem("3.4")));
        expectedResult.add(createPair(createWorkItem("1.2"), createWorkItem("1.1", "1.2", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("1.2.1"), createWorkItem("1.1.1", "1.2.1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.9"), createWorkItem("1.1.2", "2.9", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.9-1"), createWorkItem("1.1.2-1", "2.9-1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("1.2", "1.1", MergeMoveDirection.UP), createWorkItem("1.1")));
        expectedResult.add(createPair(createWorkItem("1.2.1", "1.1.1", MergeMoveDirection.UP), createWorkItem("1.1.1")));
        expectedResult.add(createPair("1.2.1-1", null));
        expectedResult.add(createPair("2", "2"));
        expectedResult.add(createPair(createWorkItem("2.1", "3.3", MergeMoveDirection.DOWN), createWorkItem("3.3")));
        expectedResult.add(createPair(createWorkItem("2.1-1", "3.3-1", MergeMoveDirection.DOWN), createWorkItem("3.3-1")));
        expectedResult.add(createPair(createWorkItem("2.1.1"), createWorkItem("2.1", "2.1.1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.1.1-1"), createWorkItem("2.1-1", "2.1.1-1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.1.1", "2.1", MergeMoveDirection.UP), createWorkItem("2.1")));
        expectedResult.add(createPair(createWorkItem("2.1.1-1", "2.1-1", MergeMoveDirection.UP), createWorkItem("2.1-1")));
        expectedResult.add(createPair("2.2", "2.2"));
        expectedResult.add(createPair("2.2-1", "2.2-1"));
        expectedResult.add(createPair("2.3", null));
        expectedResult.add(createPair(createWorkItem("2.4"), createWorkItem("2.3", "2.4", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.4-1"), createWorkItem("2.3-1", "2.4-1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.4", "2.3", MergeMoveDirection.UP), createWorkItem("2.3")));
        expectedResult.add(createPair(createWorkItem("2.4-1", "2.3-1", MergeMoveDirection.UP), createWorkItem("2.3-1")));
        expectedResult.add(createPair(createWorkItem("2.8"), createWorkItem("2.4", "2.8", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.8-1"), createWorkItem("2.4-1", "2.8-1", MergeMoveDirection.DOWN)));
        expectedResult.add(createPair(createWorkItem("2.5", "3", MergeMoveDirection.DOWN), createWorkItem("3")));
        expectedResult.add(createPair(createWorkItem("2.5-1", "3-1", MergeMoveDirection.DOWN), createWorkItem("3-1")));
        expectedResult.add(createPair(createWorkItem("2.6", "3.1", MergeMoveDirection.DOWN), createWorkItem("3.1")));
        expectedResult.add(createPair(createWorkItem("2.6-1", "3.1-1", MergeMoveDirection.DOWN), createWorkItem("3.1-1")));
        expectedResult.add(createPair(createWorkItem("2.7", "3.2", MergeMoveDirection.DOWN), createWorkItem("3.2")));
        expectedResult.add(createPair(createWorkItem("2.7-1", "3.2-1", MergeMoveDirection.DOWN), createWorkItem("3.2-1")));
        expectedResult.add(createPair(createWorkItem("2.8", "2.4", MergeMoveDirection.UP), createWorkItem("2.4")));
        expectedResult.add(createPair(createWorkItem("2.8-1", "2.4-1", MergeMoveDirection.UP), createWorkItem("2.4-1")));
        expectedResult.add(createPair(createWorkItem("2.5"), createWorkItem("3", "2.5", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.5-1"), createWorkItem("3-1", "2.5-1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.6"), createWorkItem("3.1", "2.6", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.6-1"), createWorkItem("3.1-1", "2.6-1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.7"), createWorkItem("3.2", "2.7", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.7-1"), createWorkItem("3.2-1", "2.7-1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.1"), createWorkItem("3.3", "2.1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.1-1"), createWorkItem("3.3-1", "2.1-1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("1.1"), createWorkItem("3.4", "1.1", MergeMoveDirection.UP)));
        expectedResult.add(createPair(createWorkItem("2.9", "1.1.2", MergeMoveDirection.UP), createWorkItem("1.1.2")));
        expectedResult.add(createPair(createWorkItem("2.9-1", "1.1.2-1", MergeMoveDirection.UP), createWorkItem("1.1.2-1")));
        expectedResult.add(createPair("2.10", null));
        expectedResult.add(createPair(null, "3.5"));

        assertEquals(expectedResult.size(), movedItemsHandled.size());

        for (int i = 0; i < expectedResult.size(); i++) {
            WorkItemsPair expectedPair = expectedResult.get(i);
            WorkItemsPair actualPair = movedItemsHandled.get(i);

            assertItemsEqual(i, "LEFT", expectedPair.getLeftWorkItem(), actualPair.getLeftWorkItem());
            assertItemsEqual(i, "RIGHT", expectedPair.getRightWorkItem(), actualPair.getRightWorkItem());
        }
    }

    @Test
    void testGetDocumentsContentDiff() {
        IDataService dataService = mock(IDataService.class);
        IRevision revision = mock(IRevision.class);
        when(dataService.getLastStorageRevision()).thenReturn(revision);

        IModule leftDocument = mock(IModule.class);
        when(leftDocument.getHomePageContent()).thenReturn(Text.html("""
                    <h2 id="polarion_wiki macro name=module-workitem;params=id=AA-1"></h2>
                    <h3 id="polarion_wiki macro name=module-workitem;params=id=AA-2"></h3>
                    <p>Paragraph above</p>
                    <div id="polarion_wiki macro name=module-workitem;params=id=AA-3"></div>
                    <div id="polarion_wiki macro name=module-workitem;params=id=AA-4"></div>
                """));
        ILocation leftDocumentLocation = mock(ILocation.class);
        when(leftDocument.getModuleLocation()).thenReturn(leftDocumentLocation);
        when(leftDocument.getDataSvc()).thenReturn(dataService);

        IModule rightDocument = mock(IModule.class);
        when(rightDocument.getHomePageContent()).thenReturn(Text.html("""
                    <h2 id="polarion_wiki macro name=module-workitem;params=id=AA-5"></h2>
                    <h3 id="polarion_wiki macro name=module-workitem;params=id=AA-6"></h3>
                    <div id="polarion_wiki macro name=module-workitem;params=id=AA-7"></div>
                    <p>Paragraph below</p>
                    <div id="polarion_wiki macro name=module-workitem;params=id=AA-8"></div>
                """));
        ILocation rightDocumentLocation = mock(ILocation.class);
        when(rightDocument.getModuleLocation()).thenReturn(rightDocumentLocation);
        when(rightDocument.getDataSvc()).thenReturn(dataService);

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", "rev1")).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", "rev1")).thenReturn(rightDocument);

        String linkRole = "link-role";

        ITrackerProject trackerProject = mock(ITrackerProject.class);
        when(leftDocument.getProject()).thenReturn(trackerProject);
        when(rightDocument.getProject()).thenReturn(trackerProject);

        ILinkRoleOpt linkRoleObjectMock = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(linkRole, trackerProject)).thenReturn(linkRoleObjectMock);

        List<WorkItemsPair> pairedWorkItems = new ArrayList<>();
        pairedWorkItems.add(createWorkItemsPair("AA-1", "AA-5"));
        pairedWorkItems.add(createWorkItemsPair("AA-2", "AA-6"));
        pairedWorkItems.add(createWorkItemsPair("AA-3", "AA-7"));
        pairedWorkItems.add(createWorkItemsPair("AA-4", "AA-8"));
        when(polarionService.getPairedWorkItems(leftDocument, rightDocument, false, linkRoleObjectMock, Collections.emptyList())).thenReturn(pairedWorkItems);

        when(polarionService.renderDocumentContentBlocks(leftDocument, List.of("<p>Paragraph above</p>"))).thenReturn(List.of("<p>Paragraph above</p>"));
        when(polarionService.renderDocumentContentBlocks(rightDocument, List.of("<p>Paragraph below</p>"))).thenReturn(List.of("<p>Paragraph below</p>"));

        DocumentIdentifier leftDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").revision("rev1").build();
        DocumentIdentifier rightDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").revision("rev1").build();

        DocumentsContentDiff result = diffService.getDocumentsContentDiff(new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, linkRole, NamedSettings.DEFAULT_NAME, null, null));
        assertNotNull(result);
        assertEquals(4, result.getPairedContentAnchors().size());

        List<DocumentContentAnchorsPair> expectedPairedAnchors = new ArrayList<>();
        expectedPairedAnchors.add(DocumentContentAnchorsPair.builder()
                .leftAnchor(DocumentContentAnchor.builder().id("AA-1").contentAbove("").contentBelow("").build())
                .rightAnchor(DocumentContentAnchor.builder().id("AA-5").contentAbove("").contentBelow("").build())
                .build());

        expectedPairedAnchors.add(DocumentContentAnchorsPair.builder()
                .leftAnchor(DocumentContentAnchor.builder().id("AA-2").contentAbove("").contentBelow("").build())
                .rightAnchor(DocumentContentAnchor.builder().id("AA-6").contentAbove("").contentBelow("").build())
                .build());

        expectedPairedAnchors.add(DocumentContentAnchorsPair.builder()
                .leftAnchor(DocumentContentAnchor.builder().id("AA-3").contentAbove("<p>Paragraph above</p>").contentBelow("").build())
                .rightAnchor(DocumentContentAnchor.builder().id("AA-7").contentAbove("").contentBelow("").build())
                .blocksAbove(List.of(ContentBlockDiff.builder().index(0).kind(ContentBlockDiff.Kind.TEXT)
                        .leftDiff("<p><span class=\"diff-html-removed\" id=\"added-diff-0\" previous=\"first-diff\" changeId=\"added-diff-0\" next=\"last-diff\">Paragraph above</span></p>")
                        .rightDiff("<p><span class=\"diff-html-removed\" id=\"removed-diff-0\" previous=\"first-diff\" changeId=\"removed-diff-0\" next=\"last-diff\">Paragraph above</span></p>").build()))
                .build());

        expectedPairedAnchors.add(DocumentContentAnchorsPair.builder()
                .leftAnchor(DocumentContentAnchor.builder().id("AA-4").contentAbove("").contentBelow("").build())
                .rightAnchor(DocumentContentAnchor.builder().id("AA-8").contentAbove("<p>Paragraph below</p>").contentBelow("").build())
                .blocksAbove(List.of(ContentBlockDiff.builder().index(0).kind(ContentBlockDiff.Kind.TEXT)
                        .leftDiff("<p><span class=\"diff-html-added\" id=\"removed-diff-0\" previous=\"first-diff\" changeId=\"removed-diff-0\" next=\"last-diff\">Paragraph below</span></p>")
                        .rightDiff("<p><span class=\"diff-html-added\" id=\"added-diff-0\" previous=\"first-diff\" changeId=\"added-diff-0\" next=\"last-diff\">Paragraph below</span></p>").build()))
                .build());

        for (int i = 0; i < expectedPairedAnchors.size(); i++) {
            DocumentContentAnchorsPair expectedPairedAnchor = expectedPairedAnchors.get(i);
            DocumentContentAnchorsPair actualPairedAnchor = result.getPairedContentAnchors().get(i);

            assertAnchorsEqual(i, "LEFT", expectedPairedAnchor.getLeftAnchor(), actualPairedAnchor.getLeftAnchor());
            assertAnchorsEqual(i, "RIGHT", expectedPairedAnchor.getRightAnchor(), actualPairedAnchor.getRightAnchor());
            assertEquals(expectedPairedAnchor.getBlocksAbove(), actualPairedAnchor.getBlocksAbove(), "Blocks above of pair " + i);
            assertEquals(expectedPairedAnchor.getBlocksBelow(), actualPairedAnchor.getBlocksBelow(), "Blocks below of pair " + i);
        }
    }

    @Test
    void testGetDocumentsContentDiffDiffsWikiBlocksOnTheirOwn() {
        String wikiOne = "<div id=\"polarion_editor_html_block1\" class=\"polarion-dle-wiki-block\"><pre class=\"polarion-dle-wiki-block-source\">one</pre></div>";
        String wikiOneChanged = "<div id=\"polarion_editor_html_block1\" class=\"polarion-dle-wiki-block\"><pre class=\"polarion-dle-wiki-block-source\">one, changed</pre></div>";
        String wikiTwo = "<div id=\"polarion_editor_html_block2\" class=\"polarion-dle-wiki-block\"><pre class=\"polarion-dle-wiki-block-source\">two</pre></div>";
        IModule leftDocument = mockSameDocumentForDiff();
        Text leftContent = Text.html("<h2 id=\"polarion_wiki macro name=module-workitem;params=id=AA-1\"></h2><p>Paragraph</p>" + wikiOne + wikiTwo + "<p>Last</p>");
        when(leftDocument.getHomePageContent()).thenReturn(leftContent);
        IModule rightDocument = mockSameDocumentForDiff();
        Text rightContent = Text.html("<h2 id=\"polarion_wiki macro name=module-workitem;params=id=BB-1\"></h2><p>Paragraph</p>" + wikiOneChanged + "<p>Last</p>");
        when(rightDocument.getHomePageContent()).thenReturn(rightContent);

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", null)).thenReturn(rightDocument);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById("link-role", leftDocument.getProject())).thenReturn(linkRole);
        List<WorkItemsPair> pairedWorkItems = new ArrayList<>(List.of(createWorkItemsPair("AA-1", "BB-1")));
        when(polarionService.getPairedWorkItems(leftDocument, rightDocument, false, linkRole, Collections.emptyList())).thenReturn(pairedWorkItems);
        // a block renders as the wiki source it holds, so that the changed wiki block differs from its counterpart
        when(polarionService.renderDocumentContentBlocks(any(), anyList())).thenAnswer(invocation -> invocation.<List<String>>getArgument(1).stream()
                .map(html -> Jsoup.parseBodyFragment(html).body().text()).map(text -> "<p>" + text + "</p>").toList());

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").build();

        DocumentsContentDiff result = diffService.getDocumentsContentDiff(new DocumentsDiffParams(left, right, false, "link-role", NamedSettings.DEFAULT_NAME, null, null));

        // blocks: (Paragraph, Paragraph), (one, one changed), (two, -), (Last, Last); the unchanged text blocks are left out
        List<ContentBlockDiff> blocks = result.getPairedContentAnchors().get(0).getBlocksBelow();
        assertEquals(List.of(1, 2), blocks.stream().map(ContentBlockDiff::getIndex).toList());
        assertEquals(List.of(ContentBlockDiff.Kind.WIKI, ContentBlockDiff.Kind.WIKI), blocks.stream().map(ContentBlockDiff::getKind).toList());
        assertTrue(blocks.get(0).getRightDiff().contains("changed"));
        assertTrue(result.getPairedContentAnchors().get(0).getBlocksAbove().isEmpty());
        assertEquals("<p>Paragraph</p><p>one</p><p>two</p><p>Last</p>", result.getPairedContentAnchors().get(0).getLeftAnchor().getContentBelow());
    }

    @Test
    @SuppressWarnings("java:S125") // false positive
    void testPairBranchedParagraphs() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);

        // What getPairedParagraphs returns: H1 matched to RH1, H2 unmatched, RH3 added in the branch
        WorkItem matchedRight = WorkItem.builder().id("RH1").outlineNumber("1").title("Header").build();
        WorkItem addedRight = WorkItem.builder().id("RH3").outlineNumber("3").title("New header").build();
        List<WorkItemsPair> paragraphPairs = List.of(
                WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("H1").outlineNumber("1").title("Header").build()).rightWorkItem(matchedRight).build(),
                WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("H2").outlineNumber("2").title("Header").build()).rightWorkItem(null).build(),
                WorkItemsPair.builder().leftWorkItem(null).rightWorkItem(addedRight).build()
        );
        when(polarionService.getPairedParagraphs(leftDocument, rightDocument)).thenReturn(paragraphPairs);

        // What getPairedWorkItems(branched) produced: left paragraphs unpaired, non-paragraph items paired by link
        WorkItemsPair leftParagraph1 = WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("H1").outlineNumber("1").build()).rightWorkItem(null).build();
        WorkItemsPair pairedItem = WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("WI-1").outlineNumber("1-1").build()).rightWorkItem(WorkItem.builder().id("WI-2").outlineNumber("1-1").build()).build();
        WorkItemsPair leftParagraph2 = WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("H2").outlineNumber("2").build()).rightWorkItem(null).build();
        WorkItemsPair leftOnlyItem = WorkItemsPair.builder().leftWorkItem(WorkItem.builder().id("WI-3").outlineNumber("2-1").build()).rightWorkItem(null).build();
        List<WorkItemsPair> pairedWorkItems = new ArrayList<>(List.of(leftParagraph1, pairedItem, leftParagraph2, leftOnlyItem));

        List<WorkItemsPair> result = diffService.pairBranchedParagraphs(leftDocument, rightDocument, pairedWorkItems);

        // Left paragraph H1 got its matched right counterpart, ordering preserved
        assertEquals("RH1", result.get(0).getRightWorkItem().getId());
        // Paired non-paragraph item untouched
        assertEquals("WI-2", result.get(1).getRightWorkItem().getId());
        // Left paragraph H2 has no title match - stays unpaired
        assertNull(result.get(2).getRightWorkItem());
        // Non-structural left-only item is not a paragraph - stays unpaired
        assertNull(result.get(3).getRightWorkItem());
        // Right paragraph added in the branch is inserted as {null, right}
        assertNull(result.get(4).getLeftWorkItem());
        assertEquals(5, result.size());
        assertTrue(result.stream().anyMatch(pair -> pair.getLeftWorkItem() == null && pair.getRightWorkItem() != null && "RH3".equals(pair.getRightWorkItem().getId())));
    }

    @Test
    void testGetFieldsDiff() {
        IModule left = mock(IModule.class);
        IModule right = mock(IModule.class);

        when(left.getCustomFieldsList()).thenReturn(List.of("C1", "C2", "C3", "L1", "L2", "L3"));
        when(right.getCustomFieldsList()).thenReturn(List.of("R1", "R2", "R3", "C1", "C2", "C3"));

        when(left.getFieldLabel(anyString())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[0]);
        when(right.getFieldLabel(anyString())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[0]);

        ICustomField rightCustomField = mock(ICustomField.class);
        when(right.getCustomFieldPrototype(anyString())).thenReturn(rightCustomField);
        ICustomField leftCustomField = mock(ICustomField.class);
        when(left.getCustomFieldPrototype(anyString())).thenReturn(leftCustomField);

        when(left.getProjectId()).thenReturn("projectId");

        when(polarionService.getFieldValue(any(), anyString(), any())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[1]);

        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("C1", "C2", "C3", "L1", "L2", "L3", "R1", "R2", "R3")).build();
        Collection<DocumentsFieldsPair> result = diffService.getFieldsDiff(left, right, model, false, true);
        assertEquals(3, result.size());

        result = diffService.getFieldsDiff(left, right, model, false, false);
        assertEquals(9, result.size());
    }

    @Test
    void testGetFieldsDiffComparesOnlyConfiguredFields() {
        IModule left = mock(IModule.class);
        IModule right = mock(IModule.class);

        when(left.getCustomFieldsList()).thenReturn(List.of("C1", "C2", "L1"));
        when(right.getCustomFieldsList()).thenReturn(List.of("C1", "C2", "R1"));

        when(left.getFieldLabel(anyString())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[0]);
        when(right.getFieldLabel(anyString())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[0]);

        ICustomField rightCustomField = mock(ICustomField.class);
        when(right.getCustomFieldPrototype(anyString())).thenReturn(rightCustomField);
        ICustomField leftCustomField = mock(ICustomField.class);
        when(left.getCustomFieldPrototype(anyString())).thenReturn(leftCustomField);

        when(left.getProjectId()).thenReturn("projectId");
        when(polarionService.getFieldValue(any(), anyString(), any())).thenAnswer((Answer<String>) i -> (String) i.getArguments()[1]);

        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("R1", "C2", "unknown")).build();

        Collection<DocumentsFieldsPair> mutual = diffService.getFieldsDiff(left, right, model, false, true);
        assertEquals(List.of("C2"), mutual.stream().map(pair -> pair.getLeftField().getId()).toList());

        Collection<DocumentsFieldsPair> all = diffService.getFieldsDiff(left, right, model, false, false);
        assertEquals(List.of("C2", "R1"), all.stream().map(pair -> pair.getLeftField().getId()).toList());

        FieldsDiffModel emptyModel = new FieldsDiffModel();
        assertTrue(diffService.getFieldsDiff(left, right, emptyModel, false, false).isEmpty());
    }

    @Test
    void testFindWorkItemsPairs() {
        String leftProjectId = "left-project";
        String leftProjectName = "Left project";
        String rightProjectId = "right-project";
        String rightProjectName = "Right project";
        List<String> leftWorkItemIds = List.of("LP-1", "LP-2", "LP-3", "LP-4", "LP-5");
        String linkRole = "link-role";

        ITrackerProject leftTrackerProjectMock = mock(ITrackerProject.class);
        when(polarionService.getTrackerProject(leftProjectId)).thenReturn(leftTrackerProjectMock);

        ILinkRoleOpt linkRoleObjectMock = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(linkRole, leftTrackerProjectMock)).thenReturn(linkRoleObjectMock);

        IProject leftProjectMock = mock(IProject.class);
        when(leftProjectMock.getId()).thenReturn(leftProjectId);
        when(leftProjectMock.getName()).thenReturn(leftProjectName);
        when(polarionService.getProject(leftProjectId)).thenReturn(leftProjectMock);
        when(polarionService.userAuthorizedForMerge(leftProjectId)).thenReturn(true);

        IProject rightProjectMock = mock(IProject.class);
        when(rightProjectMock.getId()).thenReturn(rightProjectId);
        when(rightProjectMock.getName()).thenReturn(rightProjectName);
        when(polarionService.getProject(rightProjectId)).thenReturn(rightProjectMock);
        when(polarionService.userAuthorizedForMerge(rightProjectId)).thenReturn(false);

        IWorkItem lp1Mock = mock(IWorkItem.class);
        when(lp1Mock.getId()).thenReturn("LP-1");
        IWorkItem lp2Mock = mock(IWorkItem.class);
        when(lp2Mock.getId()).thenReturn("LP-2");
        IWorkItem lp3Mock = mock(IWorkItem.class);
        when(lp3Mock.getId()).thenReturn("LP-3");
        IWorkItem lp4Mock = mock(IWorkItem.class);
        when(lp4Mock.getId()).thenReturn("LP-4");
        IWorkItem lp5Mock = mock(IWorkItem.class);
        when(lp5Mock.getId()).thenReturn("LP-5");
        List<IWorkItem> leftWorkItems = List.of(lp1Mock, lp2Mock, lp3Mock, lp4Mock, lp5Mock);
        when(polarionService.getWorkItems(leftProjectId, leftWorkItemIds)).thenReturn(leftWorkItems);

        IWorkItem rp1Mock = mock(IWorkItem.class);
        when(rp1Mock.getId()).thenReturn("RP-1");
        when(polarionService.getPairedWorkItems(lp1Mock, rightProjectId, linkRole)).thenReturn(List.of(rp1Mock));

        when(polarionService.getPairedWorkItems(lp2Mock, rightProjectId, linkRole)).thenReturn(Collections.emptyList());
        when(polarionService.getPairedWorkItems(lp3Mock, rightProjectId, linkRole)).thenReturn(Collections.emptyList());

        IWorkItem rp2Mock = mock(IWorkItem.class);
        IWorkItem rp3Mock = mock(IWorkItem.class);
        when(polarionService.getPairedWorkItems(lp4Mock, rightProjectId, linkRole)).thenReturn(List.of(rp2Mock, rp3Mock));

        IWorkItem rp4Mock = mock(IWorkItem.class);
        when(rp4Mock.getId()).thenReturn("RP-4");
        when(polarionService.getPairedWorkItems(lp5Mock, rightProjectId, linkRole)).thenReturn(List.of(rp4Mock));

        WorkItemsPairs realResult = diffService.findWorkItemsPairs(new WorkItemsPairsParams(leftProjectId, rightProjectId, leftWorkItemIds, linkRole));

        Collection<WorkItemsPair> pairedWorkItems = new ArrayList<>();
        pairedWorkItems.add(WorkItemsPair.of(lp1Mock, rp1Mock));
        pairedWorkItems.add(WorkItemsPair.of(lp2Mock, null));
        pairedWorkItems.add(WorkItemsPair.of(lp3Mock, null));
        pairedWorkItems.add(WorkItemsPair.of(lp5Mock, rp4Mock));

        WorkItemsPairs expectedResult = WorkItemsPairs.builder()
                .leftProject(Project.builder()
                        .id(leftProjectId)
                        .name(leftProjectName)
                        .authorizedForMerge(true)
                        .build())
                .rightProject(Project.builder()
                        .id(rightProjectId)
                        .name(rightProjectName)
                        .authorizedForMerge(false)
                        .build())
                .pairedWorkItems(pairedWorkItems)
                .leftWorkItemIdsWithRedundancy(List.of("LP-4"))
                .build();

        assertEquals(expectedResult, realResult);
    }

    @Test
    void testBuildWorkItem() {
        // Mock necessary objects
        IWorkItem mockWorkItem = mock(IWorkItem.class);
        Set<String> fieldIds = Set.of("description", "status");

        // Basic work item properties setup
        String workItemId = "TEST-123";
        String title = "Test Work Item";
        String projectId = "TestProject";
        IContextId contextId = mock(IContextId.class);

        when(mockWorkItem.getId()).thenReturn(workItemId);
        when(mockWorkItem.getTitle()).thenReturn(title);
        when(mockWorkItem.getProjectId()).thenReturn(projectId);
        when(mockWorkItem.getRevision()).thenReturn("123");

        when(mockWorkItem.getContextId()).thenReturn(contextId);

        // Mock polarionService.getGeneralFields and polarionService.getCustomFields
        FieldMetadata statusMetadata = createMockFieldMetadata("status");
        when(polarionService.getGeneralFields(anyString(), any(), nullable(String.class))).thenReturn(Set.of(statusMetadata));
        FieldMetadata customFieldMetadata = createMockFieldMetadata("customField");
        when(polarionService.getCustomFields(anyString(), any(), isNull())).thenReturn(Set.of(customFieldMetadata));

        // Test with basic parameters
        WorkItem result = diffService.buildWorkItem(mockWorkItem, fieldIds, null, false, null, false);

        // Verify basic properties
        assertNotNull(result);
        assertEquals(workItemId, result.getId());
        assertEquals(title, result.getTitle());
        assertEquals(projectId, result.getProjectId());
    }

    private FieldMetadata createMockFieldMetadata(String fieldId) {
        FieldMetadata metadata = mock(FieldMetadata.class);
        when(metadata.getId()).thenReturn(fieldId);
        IEnumType enumType = mock(IEnumType.class);
        lenient().when(metadata.getType()).thenReturn(enumType);
        return metadata;
    }

    @Test
    void testGetFieldValueWithEnumIdComparisonMode() {
        WorkItem workItemMock = mock(WorkItem.class);
        IEnumType fieldTypeMock = mock(IEnumType.class);
        IEnumOption enumOptionMock = mock(IEnumOption.class);
        when(polarionService.getFieldValue(any(), any(), any())).thenReturn(enumOptionMock);
        when(enumOptionMock.getId()).thenReturn("enumId");

        Object result = diffService.getFieldValue(null, "someEnumField", workItemMock, fieldTypeMock, true);

        assertEquals("enumId", result);
    }

    @Test
    void testGetFieldValueWithEnumListComparisonMode() {
        WorkItem workItemMock = mock(WorkItem.class);
        IEnumType fieldTypeMock = mock(IEnumType.class);
        ITypedList typedListMock = mock(ITypedList.class);

        String fieldId = "someEnumListField";
        List<IEnumOption> enumList = List.of(mock(IEnumOption.class), mock(IEnumOption.class));
        when(polarionService.getFieldValue(any(), anyString(), any())).thenReturn(typedListMock);
        when(typedListMock.stream()).thenReturn(enumList.stream());
        when(enumList.get(0).getId()).thenReturn("enumId");
        when(enumList.get(1).getId()).thenReturn("enumId");

        Object result = diffService.getFieldValue(null, fieldId, workItemMock, fieldTypeMock, true);

        assertEquals(List.of("enumId", "enumId"), result);
    }

    // ==================== getIndex() method tests ====================

    @Test
    void testGetIndex_emptyList_returnsMinusOne() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        WorkItemsPair surrogate = createPair("1", "2");

        int result = diffService.getIndex(surrogate, new ArrayList<>(), comparator, DiffService.DiffSide.RIGHT);

        assertEquals(-1, result);
    }

    @Test
    void testGetIndex_surrogateGreaterThanAllItems_returnsMinusOne() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("2", "2"));

        WorkItemsPair surrogate = createPair("3", "3");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        assertEquals(-1, result);
    }

    @Test
    void testGetIndex_surrogateLessThanFirstItem_returnsOne() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("2", "2"));
        pairs.add(createPair("3", "3"));

        WorkItemsPair surrogate = createPair("1", "1");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        assertEquals(1, result);
    }

    @Test
    void testGetIndex_surrogateInMiddle_returnsCorrectIndex() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("3", "3"));
        pairs.add(createPair("5", "5"));

        WorkItemsPair surrogate = createPair("2", "2");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        assertEquals(1, result);
    }

    @Test
    void testGetIndex_withLeftSide_usesLeftItemAsBase() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "5"));
        pairs.add(createPair("3", "2"));

        // Surrogate with right outline "2.5" - when using LEFT side, base is leftItem
        WorkItemsPair surrogate = createPair("2", "2.5");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.LEFT);

        // With LEFT side, baseItem is leftItem: "1" then "3"
        // Surrogate right is "2.5", comparing with baseItem (left): "1" < "2.5", "3" > "2.5"
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_inlinedItemsUpdateIndex() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("1-1", "1-1")); // Inlined under "1"
        pairs.add(createPair("1-2", "1-2")); // Inlined under "1"
        pairs.add(createPair("3", "3"));

        WorkItemsPair surrogate = createPair("2", "2");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Surrogate "2" should be placed after the inlined items but before "3"
        assertEquals(3, result);
    }

    @Test
    void testGetIndex_surrogateIsInlinedAndCurrentIsNot_returnsCurrentIndex() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("2", "2"));

        // Surrogate is an inline item of "1"
        WorkItemsPair surrogate = createPair("1-1", "1-1");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Surrogate "1-1" is inlined under indexed "1", current "2" is not inlined
        // Should return index of "2" which is 1
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_bothCurrentAndSurrogateAreInlined_surrogateSmaller_returnsCurrentIndex() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("1-2", "1-2")); // Inlined under "1"
        pairs.add(createPair("1-3", "1-3")); // Inlined under "1"

        // Surrogate is also inlined under "1" but smaller than "1-2"
        WorkItemsPair surrogate = createPair("1-1", "1-1");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Both current "1-2" and surrogate "1-1" are inlined under "1"
        // Since "1-2" > "1-1", should return index 1
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_bothCurrentAndSurrogateAreInlined_surrogateLarger_continuesLoop() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("1-1", "1-1")); // Inlined under "1"
        pairs.add(createPair("1-2", "1-2")); // Inlined under "1"
        pairs.add(createPair("2", "2"));

        // Surrogate is also inlined under "1" but larger than existing inlines
        WorkItemsPair surrogate = createPair("1-3", "1-3");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Surrogate "1-3" > all inlined items, should be placed before "2"
        assertEquals(3, result);
    }

    @Test
    void testGetIndex_pairedItemHasMovedOutlineNumber_andGreaterThanSurrogate_returnsIndex() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));

        // Create pair where pairedItem (left when side=RIGHT) has movedOutlineNumber
        WorkItem leftItem = createWorkItem("3", "1.5", MergeMoveDirection.UP);
        WorkItem rightItem = createWorkItem("2");
        pairs.add(createPair(leftItem, rightItem));

        WorkItemsPair surrogate = createPair("1.5", "1.5");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // pairedItem (leftItem) has movedOutlineNumber and outline "3" > "1.5"
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_pairedItemHasMovedOutlineNumber_andSmallerThanSurrogate_continuesLoop() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));

        // Create pair where pairedItem has movedOutlineNumber but is smaller than surrogate
        WorkItem leftItem = createWorkItem("1.5", "1", MergeMoveDirection.DOWN);
        WorkItem rightItem = createWorkItem("2");
        pairs.add(createPair(leftItem, rightItem));

        pairs.add(createPair("4", "4"));

        WorkItemsPair surrogate = createPair("3", "3");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // pairedItem outline "1.5" < "3", else-if doesn't match so loop continues without updating index
        // At i=2, "4" > "3" triggers return index+1 = 0+1 = 1
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_baseItemIsNull_skipsComparison() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("2", null)); // Right item (baseItem for RIGHT side) is null
        pairs.add(createPair("4", "4"));

        WorkItemsPair surrogate = createPair("3", "3");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Index 1 has null baseItem (right), skips comparison without updating index
        // At i=2, "4" > "3" triggers return index+1 = 0+1 = 1
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_baseItemIsInlineNotStructural_skipsComparison() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("2", "1-1")); // Right item contains "-", so not structural
        pairs.add(createPair("4", "4"));

        WorkItemsPair surrogate = createPair("3", "3");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // Index 1 has non-structural baseItem "1-1", should skip and continue to index 2
        assertEquals(2, result);
    }

    @Test
    void testGetIndex_pairedItemIsNull_comparesWithBaseItem() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair(null, "3")); // Left item (pairedItem for RIGHT side) is null

        WorkItemsPair surrogate = createPair("2", "2");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        // pairedItem is null, so condition (pairedItem == null || ...) is true
        // baseItem "3" > surrogate "2", returns index + 1 = 1
        assertEquals(1, result);
    }

    @Test
    void testGetIndex_complexScenarioWithMultipleInlinedItems() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("1-1", "1-1"));
        pairs.add(createPair("1-2", "1-2"));
        pairs.add(createPair("2", "2"));
        pairs.add(createPair("2-1", "2-1"));
        pairs.add(createPair("3", "3"));

        // Surrogate should be placed between "2-1" and "3"
        WorkItemsPair surrogate = createPair("2.5", "2.5");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.RIGHT);

        assertEquals(5, result);
    }

    @Test
    void testGetIndex_leftSideWithNullPairedItem() {
        OutlineNumberComparator comparator = new OutlineNumberComparator();
        List<WorkItemsPair> pairs = new ArrayList<>();
        pairs.add(createPair("1", "1"));
        pairs.add(createPair("3", null)); // Right item is null, which is pairedItem for LEFT side

        WorkItemsPair surrogate = createPair("2", "2");

        int result = diffService.getIndex(surrogate, pairs, comparator, DiffService.DiffSide.LEFT);

        // Using LEFT side: baseItem is leftItem "3", pairedItem is rightItem (null)
        // Since pairedItem is null, compares baseItem "3" > surrogate right "2"
        assertEquals(1, result);
    }

    private void assertItemsEqual(int index, String side, WorkItem expected, WorkItem actual) {
        if (expected == null && actual == null) {
            return;
        }

        if (expected == null || actual == null) {
            fail(String.format("Items don't match [%s/%s]: EXPECTED {%s} - ACTUAL {%s}",
                    index, side,
                    expected == null ? "null" : "not null",
                    actual == null ? "null" : "not null"));
        } else if (!(Objects.equals(expected.getOutlineNumber(), actual.getOutlineNumber())
                && Objects.equals(expected.getMovedOutlineNumber(), actual.getMovedOutlineNumber())
                && Objects.equals(expected.getMoveDirection(), actual.getMoveDirection()))) {
            fail(String.format("Items don't match [%s/%s]: EXPECTED {%s, %s, %s} - ACTUAL {%s, %s, %s}",
                    index, side,
                    expected.getOutlineNumber(), expected.getMovedOutlineNumber(), expected.getMoveDirection(),
                    actual.getOutlineNumber(), actual.getMovedOutlineNumber(), actual.getMoveDirection()));
        }
    }

    private WorkItemsPair createPair(String leftOutlineNumber, String rightOutlineNumber) {
        return createPair(leftOutlineNumber != null ? createWorkItem(leftOutlineNumber) : null, rightOutlineNumber != null ? createWorkItem(rightOutlineNumber) : null);
    }

    private WorkItemsPair createPair(WorkItem leftWorkItem, WorkItem rightWorkItem) {
        WorkItemsPair.WorkItemsPairBuilder builder = WorkItemsPair.builder();
        if (leftWorkItem != null) {
            builder.leftWorkItem(leftWorkItem);
        }
        if (rightWorkItem != null) {
            builder.rightWorkItem(rightWorkItem).build();
        }
        return builder.build();
    }

    private WorkItem createWorkItem(String outlineNumber) {
        return createWorkItem(outlineNumber, null, null);
    }

    private WorkItem createWorkItem(String outlineNumber, String movedOutlineNumber, MergeMoveDirection moveDirection) {
        IWorkItem underlyingObject = mock(IWorkItem.class);
        WorkItem workItem = WorkItem.of(underlyingObject, outlineNumber, false, false);
        workItem.setMovedOutlineNumber(movedOutlineNumber);
        workItem.setMoveDirection(moveDirection);
        return workItem;
    }

    private WorkItemsPair createWorkItemsPair(String leftWorkItemId, String rightWorkItemId) {
        WorkItem leftWorkItem = WorkItem.builder().id(leftWorkItemId).build();
        WorkItem rightWorkItem = WorkItem.builder().id(rightWorkItemId).build();
        return WorkItemsPair.builder().leftWorkItem(leftWorkItem).rightWorkItem(rightWorkItem).build();
    }

    private void assertAnchorsEqual(int index, String side, DocumentContentAnchor expected, DocumentContentAnchor actual) {
        if (expected == null && actual == null) {
            return;
        }

        if (expected == null || actual == null) {
            fail(String.format("Anchors don't match [%s/%s]: EXPECTED {%s} - ACTUAL {%s}",
                    index, side,
                    expected == null ? "null" : "not null",
                    actual == null ? "null" : "not null"));
        } else if (!(Objects.equals(expected.getId(), actual.getId()))) {
            fail(String.format("Anchors IDs don't match [%s/%s]: EXPECTED {%s} - ACTUAL {%s}",
                    index, side, expected.getId(), actual.getId()));
        } else if (!(Objects.equals(expected.getContentAbove(), actual.getContentAbove())
                && Objects.equals(expected.getContentBelow(), actual.getContentBelow()))) {
            fail(String.format("Anchors content doesn't match [%s/%s]: EXPECTED {%s, %s} - ACTUAL {%s, %s}",
                    index, side,
                    expected.getContentAbove(), expected.getContentBelow(),
                    actual.getContentAbove(), actual.getContentBelow()));
        }
    }

    // ==================== getDocumentsDiff() method tests ====================

    @Test
    void testGetDocumentsDiffThrowsExceptionForInvalidLinkRole() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        when(leftDocument.getProject()).thenReturn(trackerProject);

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", "rev1")).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", "rev1")).thenReturn(rightDocument);
        when(polarionService.getLinkRoleById("invalid-role", trackerProject)).thenReturn(null);

        DocumentIdentifier leftDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").revision("rev1").build();
        DocumentIdentifier rightDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").revision("rev1").build();

        DocumentsDiffParams params = new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, "invalid-role", null, null, null);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(params));

        assertTrue(exception.getMessage().contains("invalid-role"));
    }

    @Test
    void testGetDocumentsDiffThrowsForMissingLinkRoleWhenDocumentsDiffer() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", "rev1")).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", "rev1")).thenReturn(rightDocument);

        DocumentIdentifier leftDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").revision("rev1").build();
        DocumentIdentifier rightDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").revision("rev1").build();

        DocumentsDiffParams nullRoleParams = new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, null, null, null, null);
        DocumentsDiffParams emptyRoleParams = new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, "", null, null, null);
        assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(nullRoleParams));
        assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(emptyRoleParams));
        verify(polarionService, never()).getLinkRoleById(anyString(), any());
    }

    @Test
    void testGetDocumentsDiffAllowsMissingLinkRoleForSameDocument() {
        IModule document = mockSameDocumentForDiff();

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev1")).thenReturn(document);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev2")).thenReturn(document);
        when(polarionService.getPairedWorkItems(eq(document), eq(document), eq(false), isNull(), anyList())).thenReturn(Collections.emptyList());
        ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache workItemsCache = mock(ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache.class);
        when(polarionService.getDocumentWorkItemsCache()).thenReturn(workItemsCache);

        DocumentIdentifier leftDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev1").build();
        DocumentIdentifier rightDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev2").build();

        org.springframework.web.context.request.ServletRequestAttributes attrs =
                mock(org.springframework.web.context.request.ServletRequestAttributes.class);
        jakarta.servlet.http.HttpServletRequest httpRequest = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(attrs.getRequest()).thenReturn(httpRequest);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attrs);
        try (org.mockito.MockedStatic<ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource> mockedWorkItemsDiffModel =
                     mockStatic(ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.class)) {
            mockedWorkItemsDiffModel.when(() -> ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel.builder().build());
            assertNotNull(diffService.getDocumentsDiff(new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, null, null, null, null)));
            assertNotNull(diffService.getDocumentsDiff(new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, "", null, null, null)));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
        // No link role lookup must happen for same-document compare with empty linkRoleId.
        verify(polarionService, never()).getLinkRoleById(anyString(), any());
    }

    @Test
    void testGetDocumentsDiffForBranchedDocumentsUsesBranchedFromRoleAndSkipsMovedItemsHandling() {
        IModule leftDocument = mockSameDocumentForDiff();
        IModule rightDocument = mockSameDocumentForDiff();

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", null)).thenReturn(rightDocument);
        ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache workItemsCache = mock(ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache.class);
        when(polarionService.getDocumentWorkItemsCache()).thenReturn(workItemsCache);

        ILinkRoleOpt branchedRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole.BRANCHED_FROM, leftDocument.getProject())).thenReturn(branchedRole);

        List<WorkItemsPair> pairedWorkItems = List.of(createWorkItemsPair("AA-1", "AA-2"));
        when(polarionService.getPairedWorkItems(eq(leftDocument), eq(rightDocument), eq(true), eq(branchedRole), anyList())).thenReturn(pairedWorkItems);

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").build();

        org.springframework.web.context.request.ServletRequestAttributes attrs =
                mock(org.springframework.web.context.request.ServletRequestAttributes.class);
        jakarta.servlet.http.HttpServletRequest httpRequest = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(attrs.getRequest()).thenReturn(httpRequest);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attrs);
        try (org.mockito.MockedStatic<ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource> mockedWorkItemsDiffModel =
                     mockStatic(ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.class)) {
            mockedWorkItemsDiffModel.when(() -> ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel.builder().build());

            DocumentsDiff result = diffService.getDocumentsDiff(new DocumentsDiffParams(left, right, true, null, null, null, null));

            assertNotNull(result);
            // Branched diff passes the paired work items through as-is (moved-items surrogate handling must be skipped)
            assertEquals(pairedWorkItems, result.getPairedWorkItems());
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }

        // Branched documents are paired via the fixed 'branched_from' role and through the branched pairing path only
        verify(polarionService).getLinkRoleById(ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole.BRANCHED_FROM, leftDocument.getProject());
        verify(polarionService).getPairedWorkItems(eq(leftDocument), eq(rightDocument), eq(true), eq(branchedRole), anyList());
        verify(polarionService, never()).getPairedWorkItems(any(), any(), eq(false), any(), anyList());
    }

    @Test
    void testGetDocumentsDiffOmitsStructuralPairsWhenSyncStructureDisabled() {
        IModule document = mockSameDocumentForDiff();
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev1")).thenReturn(document);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev2")).thenReturn(document);
        ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache workItemsCache = mock(ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache.class);
        when(polarionService.getDocumentWorkItemsCache()).thenReturn(workItemsCache);

        WorkItemsPair fullPair = WorkItemsPair.builder()
                .leftWorkItem(WorkItem.builder().id("AA-1").outlineNumber("1-1").build())
                .rightWorkItem(WorkItem.builder().id("AA-2").outlineNumber("1-1").build())
                .build();
        WorkItemsPair addedPair = WorkItemsPair.builder()
                .leftWorkItem(null)
                .rightWorkItem(WorkItem.builder().id("AA-3").outlineNumber("2-1").build())
                .build();
        WorkItemsPair deletedPair = WorkItemsPair.builder()
                .leftWorkItem(WorkItem.builder().id("AA-4").outlineNumber("3-1").build())
                .rightWorkItem(null)
                .build();
        when(polarionService.getPairedWorkItems(eq(document), eq(document), eq(false), isNull(), anyList()))
                .thenReturn(new ArrayList<>(List.of(fullPair, addedPair, deletedPair)));

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev1").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev2").build();

        org.springframework.web.context.request.ServletRequestAttributes attrs =
                mock(org.springframework.web.context.request.ServletRequestAttributes.class);
        jakarta.servlet.http.HttpServletRequest httpRequest = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(attrs.getRequest()).thenReturn(httpRequest);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attrs);
        try (org.mockito.MockedStatic<ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource> mockedWorkItemsDiffModel =
                     mockStatic(ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.class)) {
            mockedWorkItemsDiffModel.when(() -> ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel.builder().build());

            DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, false);
            DocumentsDiff result = diffService.getDocumentsDiff(params);

            assertNotNull(result);
            // With structure sync disabled only pairs present on both sides are kept (added/deleted are dropped)
            assertEquals(1, result.getPairedWorkItems().size());
            WorkItemsPair remaining = result.getPairedWorkItems().iterator().next();
            assertEquals("AA-1", remaining.getLeftWorkItem().getId());
            assertEquals("AA-2", remaining.getRightWorkItem().getId());
            // Moved-items handling is skipped, so no pair carries a move marker
            assertNull(remaining.getLeftWorkItem().getMovedOutlineNumber());
            assertNull(remaining.getLeftWorkItem().getMoveDirection());
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void testGetDocumentsDiffKeepsStructuralPairsWhenSyncStructureDefaultsTrue() {
        IModule document = mockSameDocumentForDiff();
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev1")).thenReturn(document);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev2")).thenReturn(document);
        ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache workItemsCache = mock(ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache.class);
        when(polarionService.getDocumentWorkItemsCache()).thenReturn(workItemsCache);

        // Root outline numbers that are equal ⇒ handleMovedItems detects no move (no surrogate creation)
        WorkItemsPair fullPair = WorkItemsPair.builder()
                .leftWorkItem(WorkItem.builder().id("AA-1").outlineNumber("1").build())
                .rightWorkItem(WorkItem.builder().id("AA-2").outlineNumber("1").build())
                .build();
        WorkItemsPair addedPair = WorkItemsPair.builder()
                .leftWorkItem(null)
                .rightWorkItem(WorkItem.builder().id("AA-3").outlineNumber("2").build())
                .build();
        when(polarionService.getPairedWorkItems(eq(document), eq(document), eq(false), isNull(), anyList()))
                .thenReturn(new ArrayList<>(List.of(fullPair, addedPair)));

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev1").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev2").build();

        org.springframework.web.context.request.ServletRequestAttributes attrs =
                mock(org.springframework.web.context.request.ServletRequestAttributes.class);
        jakarta.servlet.http.HttpServletRequest httpRequest = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(attrs.getRequest()).thenReturn(httpRequest);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attrs);
        try (org.mockito.MockedStatic<ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource> mockedWorkItemsDiffModel =
                     mockStatic(ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.class)) {
            mockedWorkItemsDiffModel.when(() -> ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel.builder().build());

            // syncStructure omitted (6-arg constructor) ⇒ defaults to true ⇒ structural (added) pair retained
            DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);
            DocumentsDiff result = diffService.getDocumentsDiff(params);

            assertNotNull(result);
            assertEquals(2, result.getPairedWorkItems().size());
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void testGetDocumentsDiffRequiresLinkRoleWhenProjectDiffers() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);
        when(polarionService.getDocumentWithFilledRevision("projectA", "space1", "doc", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("projectB", "space1", "doc", null)).thenReturn(rightDocument);

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("projectA").spaceId("space1").name("doc").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("projectB").spaceId("space1").name("doc").build();

        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(params));
    }

    @Test
    void testGetDocumentsDiffRequiresLinkRoleWhenSpaceDiffers() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space2", "doc", null)).thenReturn(rightDocument);

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space2").name("doc").build();

        // Same project + name, but different space ⇒ documents differ ⇒ linkRole still required.
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(params));
    }

    @Test
    void testGetDocumentsDiffRequiresLinkRoleWhenNameDiffers() {
        IModule leftDocument = mock(IModule.class);
        IModule rightDocument = mock(IModule.class);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", null)).thenReturn(rightDocument);

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").build();

        // Same project + space, but different name ⇒ documents differ ⇒ linkRole still required.
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> diffService.getDocumentsDiff(params));
    }

    @Test
    void testGetDocumentsContentDiffAllowsMissingLinkRoleForSameDocument() {
        IModule document = mockSameDocumentForDiff();
        when(document.getHomePageContent()).thenReturn(Text.html(""));

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev1")).thenReturn(document);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "doc", "rev2")).thenReturn(document);
        when(polarionService.getPairedWorkItems(eq(document), eq(document), eq(false), isNull(), anyList())).thenReturn(Collections.emptyList());

        DocumentIdentifier leftDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev1").build();
        DocumentIdentifier rightDocumentIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc").revision("rev2").build();

        assertNotNull(diffService.getDocumentsContentDiff(new DocumentsDiffParams(leftDocumentIdentifier, rightDocumentIdentifier, false, null, NamedSettings.DEFAULT_NAME, null, null)));
        verify(polarionService, never()).getLinkRoleById(anyString(), any());
    }

    @Test
    void testGetDocumentsContentDiffForBranchedDocumentsUsesBranchedFromRoleAndPairsParagraphs() {
        IModule leftDocument = mockSameDocumentForDiff();
        when(leftDocument.getHomePageContent()).thenReturn(Text.html(""));
        IModule rightDocument = mockSameDocumentForDiff();
        when(rightDocument.getHomePageContent()).thenReturn(Text.html(""));

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", null)).thenReturn(rightDocument);

        ILinkRoleOpt branchedRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole.BRANCHED_FROM, leftDocument.getProject())).thenReturn(branchedRole);
        when(polarionService.getPairedWorkItems(eq(leftDocument), eq(rightDocument), eq(true), eq(branchedRole), anyList())).thenReturn(new ArrayList<>());
        when(polarionService.getPairedParagraphs(leftDocument, rightDocument)).thenReturn(new ArrayList<>());

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("left").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("right").build();

        DocumentsContentDiff result = diffService.getDocumentsContentDiff(new DocumentsDiffParams(left, right, true, null, NamedSettings.DEFAULT_NAME, null, null));

        assertNotNull(result);
        // Branched content diff resolves the fixed 'branched_from' role and additionally pairs paragraphs by title
        verify(polarionService).getLinkRoleById(ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole.BRANCHED_FROM, leftDocument.getProject());
        verify(polarionService).getPairedWorkItems(eq(leftDocument), eq(rightDocument), eq(true), eq(branchedRole), anyList());
        verify(polarionService).getPairedParagraphs(leftDocument, rightDocument);
    }

    private IModule mockSameDocumentForDiff() {
        IModule document = mock(IModule.class);
        lenient().when(document.getProjectId()).thenReturn("project1");
        IDataService dataService = mock(IDataService.class);
        IRevision revision = mock(IRevision.class);
        lenient().when(revision.getName()).thenReturn("1");
        when(dataService.getLastStorageRevision()).thenReturn(revision);
        when(document.getDataSvc()).thenReturn(dataService);
        ILocation moduleLocation = mock(ILocation.class);
        when(document.getModuleLocation()).thenReturn(moduleLocation);
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        lenient().when(trackerProject.getId()).thenReturn("project1");
        lenient().when(document.getProject()).thenReturn(trackerProject);
        return document;
    }

    // ==================== getCollectionsDiff() method tests ====================

    @Test
    void testGetCollectionsDiff() {
        String leftProjectId = "leftProject";
        String rightProjectId = "rightProject";
        String leftCollectionId = "leftCollection";
        String rightCollectionId = "rightCollection";

        IBaselineCollection leftCollection = mock(IBaselineCollection.class);
        IBaselineCollection rightCollection = mock(IBaselineCollection.class);

        IProject leftProject = mock(IProject.class);
        IProject rightProject = mock(IProject.class);

        when(leftCollection.getProjectId()).thenReturn(leftProjectId);
        when(leftCollection.getId()).thenReturn(leftCollectionId);
        when(leftCollection.getName()).thenReturn("Left Collection");
        when(leftCollection.getProject()).thenReturn(leftProject);
        when(leftProject.getName()).thenReturn("Left Project Name");

        when(rightCollection.getProjectId()).thenReturn(rightProjectId);
        when(rightCollection.getId()).thenReturn(rightCollectionId);
        when(rightCollection.getName()).thenReturn("Right Collection");
        when(rightCollection.getProject()).thenReturn(rightProject);
        when(rightProject.getName()).thenReturn("Right Project Name");

        // Mock collection elements (documents) - need to fully mock IModule for Document.from()
        IDataService dataService = mock(IDataService.class);
        IRevision revision = mock(IRevision.class);
        when(revision.getName()).thenReturn("1234");
        when(dataService.getLastStorageRevision()).thenReturn(revision);
        ILocation location = mock(ILocation.class);
        when(location.getLocationPath()).thenReturn("/space/doc1");

        // Mock ITrackerProject for documents
        ITrackerProject leftTrackerProject = mock(ITrackerProject.class);
        when(leftTrackerProject.getId()).thenReturn(leftProjectId);
        when(leftTrackerProject.getName()).thenReturn("Left Project Name");

        ITrackerProject rightTrackerProject = mock(ITrackerProject.class);
        when(rightTrackerProject.getId()).thenReturn(rightProjectId);
        when(rightTrackerProject.getName()).thenReturn("Right Project Name");

        IModule leftDoc = mock(IModule.class);
        when(leftDoc.getId()).thenReturn("doc1");
        when(leftDoc.getModuleFolder()).thenReturn("folder1");
        when(leftDoc.getProject()).thenReturn(leftTrackerProject);
        when(leftDoc.getModuleLocation()).thenReturn(location);
        when(leftDoc.getTitleOrName()).thenReturn("Doc 1");
        when(leftDoc.getRevision()).thenReturn("123");
        when(leftDoc.getLastRevision()).thenReturn("123");
        when(leftDoc.getDataSvc()).thenReturn(dataService);

        IModule rightDoc = mock(IModule.class);
        when(rightDoc.getId()).thenReturn("doc1");
        when(rightDoc.getModuleFolder()).thenReturn("folder1");
        when(rightDoc.getProject()).thenReturn(rightTrackerProject);
        when(rightDoc.getModuleLocation()).thenReturn(location);
        when(rightDoc.getTitleOrName()).thenReturn("Doc 1");
        when(rightDoc.getRevision()).thenReturn("123");
        when(rightDoc.getLastRevision()).thenReturn("123");
        when(rightDoc.getDataSvc()).thenReturn(dataService);

        IBaselineCollectionElement leftElement = mock(IBaselineCollectionElement.class);
        when(leftElement.getObjectWithRevision()).thenReturn(leftDoc);

        IBaselineCollectionElement rightElement = mock(IBaselineCollectionElement.class);
        when(rightElement.getObjectWithRevision()).thenReturn(rightDoc);

        when(leftCollection.getElements()).thenReturn(List.of(leftElement));
        when(rightCollection.getElements()).thenReturn(List.of(rightElement));

        when(polarionService.getCollection(leftProjectId, leftCollectionId)).thenReturn(leftCollection);
        when(polarionService.getCollection(rightProjectId, rightCollectionId)).thenReturn(rightCollection);

        CollectionsDiffParams params = new CollectionsDiffParams(
                DocumentsCollection.builder().projectId(leftProjectId).id(leftCollectionId).build(),
                DocumentsCollection.builder().projectId(rightProjectId).id(rightCollectionId).build()
        );

        CollectionsDiff result = diffService.getCollectionsDiff(params);

        assertNotNull(result);
        assertEquals(leftProjectId, result.getLeftCollection().getProjectId());
        assertEquals(rightProjectId, result.getRightCollection().getProjectId());
        assertEquals("Left Collection", result.getLeftCollection().getName());
        assertEquals("Right Collection", result.getRightCollection().getName());
        assertNotNull(result.getPairedDocuments());
        assertEquals(1, result.getPairedDocuments().size());
    }

    @Test
    void testGetCollectionsDiffWithUnmatchedDocuments() {
        String projectId = "project";

        IBaselineCollection leftCollection = mock(IBaselineCollection.class);
        IBaselineCollection rightCollection = mock(IBaselineCollection.class);
        IProject project = mock(IProject.class);

        when(leftCollection.getProjectId()).thenReturn(projectId);
        when(leftCollection.getId()).thenReturn("left");
        when(leftCollection.getName()).thenReturn("Left");
        when(leftCollection.getProject()).thenReturn(project);
        lenient().when(project.getName()).thenReturn("Project");
        lenient().when(project.getId()).thenReturn(projectId);

        when(rightCollection.getProjectId()).thenReturn(projectId);
        when(rightCollection.getId()).thenReturn("right");
        when(rightCollection.getName()).thenReturn("Right");
        when(rightCollection.getProject()).thenReturn(project);

        // Mock required for Document.from()
        IDataService dataService = mock(IDataService.class);
        IRevision revision = mock(IRevision.class);
        lenient().when(revision.getName()).thenReturn("1234");
        lenient().when(dataService.getLastStorageRevision()).thenReturn(revision);
        ILocation location = mock(ILocation.class);
        lenient().when(location.getLocationPath()).thenReturn("/space/doc1");

        // Mock ITrackerProject for documents
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        lenient().when(trackerProject.getId()).thenReturn(projectId);
        lenient().when(trackerProject.getName()).thenReturn("Project");

        // Left has doc1, right has doc2 - no match
        IModule leftDoc = mock(IModule.class);
        when(leftDoc.getId()).thenReturn("doc1");
        when(leftDoc.getModuleFolder()).thenReturn("folder1");
        when(leftDoc.getProject()).thenReturn(trackerProject);
        when(leftDoc.getModuleLocation()).thenReturn(location);
        when(leftDoc.getTitleOrName()).thenReturn("Doc 1");
        when(leftDoc.getRevision()).thenReturn("123");
        when(leftDoc.getLastRevision()).thenReturn("123");
        when(leftDoc.getDataSvc()).thenReturn(dataService);

        IModule rightDoc = mock(IModule.class);
        when(rightDoc.getId()).thenReturn("doc2");
        lenient().when(rightDoc.getModuleFolder()).thenReturn("folder2");

        IBaselineCollectionElement leftElement = mock(IBaselineCollectionElement.class);
        when(leftElement.getObjectWithRevision()).thenReturn(leftDoc);

        IBaselineCollectionElement rightElement = mock(IBaselineCollectionElement.class);
        when(rightElement.getObjectWithRevision()).thenReturn(rightDoc);

        when(leftCollection.getElements()).thenReturn(List.of(leftElement));
        when(rightCollection.getElements()).thenReturn(List.of(rightElement));

        when(polarionService.getCollection(projectId, "left")).thenReturn(leftCollection);
        when(polarionService.getCollection(projectId, "right")).thenReturn(rightCollection);
        when(polarionService.getSpaceTitle(projectId, "folder1")).thenReturn("Folder One");

        CollectionsDiffParams params = new CollectionsDiffParams(
                DocumentsCollection.builder().projectId(projectId).id("left").build(),
                DocumentsCollection.builder().projectId(projectId).id("right").build()
        );

        CollectionsDiff result = diffService.getCollectionsDiff(params);

        assertNotNull(result);
        assertEquals(1, result.getPairedDocuments().size());
        // Left doc has no counterpart
        assertEquals("Folder One", result.getPairedDocuments().iterator().next().getLeftDocument().getSpaceTitle());
        assertNull(result.getPairedDocuments().iterator().next().getRightDocument());
    }

    @Test
    void testGetCollectionsDiffOfDeletedProject() {
        String projectId = "project";

        IBaselineCollection leftCollection = mock(IBaselineCollection.class);
        IBaselineCollection rightCollection = mock(IBaselineCollection.class);
        IProject project = mock(IProject.class);

        when(leftCollection.getProjectId()).thenReturn(projectId);
        when(leftCollection.getProject()).thenReturn(project);
        when(project.isUnresolvable()).thenReturn(true);
        when(project.getId()).thenReturn(projectId);

        when(leftCollection.getElements()).thenReturn(List.of());
        when(rightCollection.getElements()).thenReturn(List.of());

        when(polarionService.getCollection(projectId, "left")).thenReturn(leftCollection);
        when(polarionService.getCollection(projectId, "right")).thenReturn(rightCollection);

        CollectionsDiffParams params = new CollectionsDiffParams(
                DocumentsCollection.builder().projectId(projectId).id("left").build(),
                DocumentsCollection.builder().projectId(projectId).id("right").build()
        );

        ObjectNotFoundException exception = assertThrows(ObjectNotFoundException.class, () -> diffService.getCollectionsDiff(params));
        assertEquals("Project 'project' not found", exception.getMessage());
    }

    @Test
    void testGetDocumentsFieldsDiff() {
        ITrackerProject project = mock(ITrackerProject.class);
        when(project.getId()).thenReturn("project1");
        when(project.getName()).thenReturn("Project 1");

        IModule leftDocument = createMockedModule("project1", project);
        IModule rightDocument = createMockedModule("project1", project);

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", "rev1")).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", "rev1")).thenReturn(rightDocument);

        when(leftDocument.getCustomFieldsList()).thenReturn(List.of("field1", "field2"));
        when(rightDocument.getCustomFieldsList()).thenReturn(List.of("field1", "field2"));

        when(leftDocument.getFieldLabel(anyString())).thenAnswer(i -> i.getArguments()[0]);
        when(rightDocument.getFieldLabel(anyString())).thenAnswer(i -> i.getArguments()[0]);

        ICustomField customFieldPrototype = mock(ICustomField.class);
        IEnumType enumType = mock(IEnumType.class);
        when(customFieldPrototype.getType()).thenReturn(enumType);
        when(leftDocument.getCustomFieldPrototype(anyString())).thenReturn(customFieldPrototype);
        when(rightDocument.getCustomFieldPrototype(anyString())).thenReturn(customFieldPrototype);

        when(polarionService.getFieldValue(any(), anyString(), any())).thenReturn("value");
        when(polarionService.renderField(any(IModule.class), anyString())).thenReturn("<div>value</div>");
        when(polarionService.userAuthorizedForMerge("project1")).thenReturn(true);
        when(polarionService.getSpaceTitle(any(), any())).thenReturn("Space Title");

        DocumentIdentifier leftDocIdentifier = DocumentIdentifier.builder()
                .projectId("project1").spaceId("space1").name("left").revision("rev1").build();
        DocumentIdentifier rightDocIdentifier = DocumentIdentifier.builder()
                .projectId("project1").spaceId("space1").name("right").revision("rev1").build();

        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("field1", "field2")).build();
        when(polarionService.getFieldsDiffModel("project1", "Specs")).thenReturn(model);

        DocumentsFieldsDiff result = diffService.getDocumentsFieldsDiff(leftDocIdentifier, rightDocIdentifier, "Specs", false, true);

        assertNotNull(result);
        assertNotNull(result.getLeftDocument());
        assertNotNull(result.getRightDocument());
        assertEquals("Space Title", result.getLeftDocument().getSpaceTitle());
        assertEquals("Space Title", result.getRightDocument().getSpaceTitle());
        assertNotNull(result.getPairedFields());
        assertEquals(2, result.getPairedFields().size());
    }

    @Test
    void testGetDocumentsFieldsDiffWithDifferentFields() {
        ITrackerProject project = mock(ITrackerProject.class);
        when(project.getId()).thenReturn("project1");
        when(project.getName()).thenReturn("Project 1");

        IModule leftDocument = createMockedModule("project1", project);
        IModule rightDocument = createMockedModule("project1", project);

        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "left", null)).thenReturn(leftDocument);
        when(polarionService.getDocumentWithFilledRevision("project1", "space1", "right", null)).thenReturn(rightDocument);

        // Left has field1, field2; right has field2, field3
        when(leftDocument.getCustomFieldsList()).thenReturn(List.of("field1", "field2"));
        when(rightDocument.getCustomFieldsList()).thenReturn(List.of("field2", "field3"));

        when(leftDocument.getFieldLabel(anyString())).thenAnswer(i -> i.getArguments()[0]);
        when(rightDocument.getFieldLabel(anyString())).thenAnswer(i -> i.getArguments()[0]);

        ICustomField customFieldPrototype = mock(ICustomField.class);
        IEnumType enumType = mock(IEnumType.class);
        when(customFieldPrototype.getType()).thenReturn(enumType);
        when(leftDocument.getCustomFieldPrototype(anyString())).thenReturn(customFieldPrototype);
        when(rightDocument.getCustomFieldPrototype(anyString())).thenReturn(customFieldPrototype);

        when(polarionService.getFieldValue(any(), anyString(), any())).thenReturn("value");
        when(polarionService.renderField(any(IModule.class), anyString())).thenReturn("<div>value</div>");
        when(polarionService.userAuthorizedForMerge("project1")).thenReturn(true);

        DocumentIdentifier leftDocIdentifier = DocumentIdentifier.builder()
                .projectId("project1").spaceId("space1").name("left").build();
        DocumentIdentifier rightDocIdentifier = DocumentIdentifier.builder()
                .projectId("project1").spaceId("space1").name("right").build();

        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("field1", "field2", "field3")).build();
        when(polarionService.getFieldsDiffModel("project1", "Default")).thenReturn(model);

        // Test with compareOnlyMutualFields = true (should only return field2)
        DocumentsFieldsDiff result = diffService.getDocumentsFieldsDiff(leftDocIdentifier, rightDocIdentifier, "Default", false, true);
        assertEquals(1, result.getPairedFields().size());

        // Test with compareOnlyMutualFields = false (should return all 3 fields)
        result = diffService.getDocumentsFieldsDiff(leftDocIdentifier, rightDocIdentifier, "Default", false, false);
        assertEquals(3, result.getPairedFields().size());
    }

    private IModule createMockedModule(String projectId, ITrackerProject project) {
        IModule document = mock(IModule.class);
        IDataService dataService = mock(IDataService.class);
        IRevision revision = mock(IRevision.class);
        ILocation location = mock(ILocation.class);

        lenient().when(revision.getName()).thenReturn("1234");
        lenient().when(dataService.getLastStorageRevision()).thenReturn(revision);
        lenient().when(location.getLocationPath()).thenReturn("/space/doc");

        lenient().when(document.getProject()).thenReturn(project);
        lenient().when(document.getProjectId()).thenReturn(projectId);
        lenient().when(document.getModuleLocation()).thenReturn(location);
        lenient().when(document.getModuleFolder()).thenReturn("space");
        lenient().when(document.getId()).thenReturn("doc");
        lenient().when(document.getTitleOrName()).thenReturn("Document");
        lenient().when(document.getRevision()).thenReturn("123");
        lenient().when(document.getLastRevision()).thenReturn("123");
        lenient().when(document.getDataSvc()).thenReturn(dataService);

        return document;
    }

}
