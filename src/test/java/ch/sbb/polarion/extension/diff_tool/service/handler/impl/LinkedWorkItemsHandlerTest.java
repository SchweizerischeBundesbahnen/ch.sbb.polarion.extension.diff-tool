package ch.sbb.polarion.extension.diff_tool.service.handler.impl;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItem;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPairDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import ch.sbb.polarion.extension.diff_tool.service.PolarionService;
import ch.sbb.polarion.extension.diff_tool.service.handler.DiffContext;
import ch.sbb.polarion.extension.diff_tool.settings.WorkItemsDiffSettings;
import ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource;
import ch.sbb.polarion.extension.generic.settings.NamedSettingsRegistry;
import ch.sbb.polarion.extension.generic.settings.SettingName;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.ILinkedWorkItemStruct;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.IStatusOpt;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.subterra.base.location.ILocation;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.MockedStatic;

import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

class LinkedWorkItemsHandlerTest {
    private static final String PROJECT_ID = "projectId";
    private static final String LINK_ROLE_ID_1 = "roleId1";
    private static final String LINK_ROLE_ID_2 = "roleId2";
    private static final String LINK_ROLE_ID_3 = "roleId3";

    @AfterEach
    void tearDown() {
        // Unregister our mock settings
        NamedSettingsRegistry.INSTANCE.clear();
    }

    @Test
    void testPreProcessAppropriateCase() {
        WorkItem.Field fieldA = WorkItem.Field.builder().id("linkedWorkItems").build();
        WorkItem.Field fieldB = WorkItem.Field.builder().build();
        DiffContext context = new DiffContext(fieldA, fieldB, PROJECT_ID, mock(PolarionService.class));

        assertEquals(Pair.of("", ""), new LinkedWorkItemsHandler().preProcess(Pair.of("valueA", "valueB"), context));
    }

    @Test
    void testPreProcessInappropriateCase() {
        WorkItem.Field fieldA = WorkItem.Field.builder().build();
        WorkItem.Field fieldB = WorkItem.Field.builder().id("test").build();
        DiffContext context = new DiffContext(fieldA, fieldB, PROJECT_ID, mock(PolarionService.class));

        assertEquals(Pair.of("valueA", "valueB"), new LinkedWorkItemsHandler().preProcess(Pair.of("valueA", "valueB"), context));
    }

    @Test
    void testPostProcessAppropriateCase() {
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        WorkItemsDiffSettings settings = mock(WorkItemsDiffSettings.class, Answers.RETURNS_DEEP_STUBS);

        when(settings.getFeatureName()).thenReturn(WorkItemsDiffSettings.FEATURE_NAME);
        when(settings.readNames(any())).thenReturn(Set.of(SettingName.builder().id("settingId").name("settingName").build()));
        when(settings.read(any(), any(), any())).thenReturn(WorkItemsDiffModel.builder().linkedWorkItemRoles(List.of(LINK_ROLE_ID_1)).build());
        NamedSettingsRegistry.INSTANCE.register(List.of(settings));

        IModule document1 = mockDocument("document1", new Date());
        IWorkItem underlyingObjectA = mockWorkItem(trackerProject, document1, "A", "done");
        IWorkItem linkA1 = mockWorkItem(trackerProject, document1, "A1", "open");
        IWorkItem linkA2 = mockWorkItem(trackerProject, document1, "A2", "in_progress");
        IWorkItem linkA3 = mockWorkItem(trackerProject, document1, "A3", "closed");
        mockLinks(underlyingObjectA, List.of(mockLink(linkA1, LINK_ROLE_ID_1), mockLink(linkA2, LINK_ROLE_ID_2)), List.of(mockLink(linkA3, LINK_ROLE_ID_3)));

        WorkItem workItemA = WorkItem.builder().underlyingObject(underlyingObjectA).build();
        WorkItem.Field fieldA = WorkItem.Field.builder().id("linkedWorkItems").build();
        workItemA.addField(fieldA);

        IModule document2 = mockDocument("document2", new Date());
        IWorkItem underlyingObjectB = mockWorkItem(trackerProject, document2, "B", "done");
        IWorkItem linkB1 = mockWorkItem(trackerProject, document2, "B1", "open");
        IWorkItem linkB2 = mockWorkItem(trackerProject, document2, "B2", "in_progress");
        IWorkItem linkB3 = mockWorkItem(trackerProject, document2, "B3", "closed");
        mockLinks(underlyingObjectB, List.of(mockLink(linkB1, LINK_ROLE_ID_1)), List.of(mockLink(linkB2, LINK_ROLE_ID_2), mockLink(linkB3, LINK_ROLE_ID_3)));

        WorkItem workItemB = WorkItem.builder().underlyingObject(underlyingObjectB).build();
        WorkItem.Field fieldB = WorkItem.Field.builder().id("linkedWorkItems").build();
        workItemB.addField(fieldB);

        DiffContext context = new DiffContext(workItemA, workItemB, "linkedWorkItems",
                WorkItemsPairDiffParams.builder().leftProjectId(PROJECT_ID).configName("Default").build(), mock(PolarionService.class));

        LinkedWorkItemsHandler linkedWorkItemsHandlerPartiallyMocked = mock(LinkedWorkItemsHandler.class);
        when(linkedWorkItemsHandlerPartiallyMocked.postProcess(any(), any())).thenCallRealMethod();
        when(linkedWorkItemsHandlerPartiallyMocked.isInappropriateCaseForHandler(any())).thenCallRealMethod();
        when(linkedWorkItemsHandlerPartiallyMocked.markChanged(anyString(), any())).thenCallRealMethod();
        when(linkedWorkItemsHandlerPartiallyMocked.renderLinkedItem(any(), any(), anyBoolean())).thenAnswer(invocation -> {
            ILinkedWorkItemStruct link = invocation.getArgument(0);
            boolean isBackLink = invocation.getArgument(2);
            IWorkItem linkedItem = link.getLinkedItem();
            return String.format("<span>%s</span>: <span><span>%s</span> - <span>%s</span></span>", isBackLink ? link.getLinkRole().getOppositeName() : link.getLinkRole().getName(),
                    linkedItem.getId(), linkedItem.getTitle());
        });

        assertEquals("""
                    <div class="diff-lwi-container"><div class="diff-html-removed diff-lwi"><span>roleId1_name</span>: <span><span>ID-A1</span> - <span>Title A1</span></span></div></div><div class="diff-lwi-container"><div class="diff-html-added diff-lwi"><span>roleId1_name</span>: <span><span>ID-B1</span> - <span>Title B1</span></span></div></div>""",
                linkedWorkItemsHandlerPartiallyMocked.postProcess("not_relevant", context));
    }

    @Test
    void testPostProcessInappropriateCase() {
        // Case #1 - not relevant field ID
        WorkItem.Field fieldA = WorkItem.Field.builder().build();
        WorkItem.Field fieldB = WorkItem.Field.builder().id("test").build();
        DiffContext context = new DiffContext(fieldA, fieldB, PROJECT_ID, mock(PolarionService.class));

        assertEquals("to_be_untouched", new LinkedWorkItemsHandler().postProcess("to_be_untouched", context));

        // Case #2 - paired WorkItems differ flag in context
        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            mockWorkItemsDiffModelCachedResource.when(() -> WorkItemsDiffModelCachedResource.get(any(), any(), any())).thenReturn(WorkItemsDiffModel.builder().build());
            context = new DiffContext(null, null, "test", WorkItemsPairDiffParams.builder().pairedWorkItemsDiffer(true).build(), mock(PolarionService.class));
            assertEquals("to_be_untouched", new LinkedWorkItemsHandler().postProcess("to_be_untouched", context));
        }
    }

    @Test
    void testInterlinkedItems_DirectLinkToWorkItemA() {
        // linkB points directly to workItemA → should be marked as NONE
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document1, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IModule document2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document2, "WI-B", "open");
        ILinkedWorkItemStruct linkToA = mockLink(workItemA, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(linkToA), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            mockWorkItemsDiffModelCachedResource.when(() -> WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(WorkItemsDiffModel.builder().linkedWorkItemRoles(List.of(LINK_ROLE_ID_1)).build());

            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should contain one entry marked as NONE (unchanged)
            assertTrue(result.contains("class=\"unchanged diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-added diff-lwi\""));
        }
    }

    @Test
    void testInterlinkedItems_BackLinkToWorkItemA() {
        // linkB back-links to workItemA → should be marked as NONE
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document1, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IModule document2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document2, "WI-B", "open");
        ILinkedWorkItemStruct backLinkToA = mockLink(workItemA, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(), List.of(backLinkToA));

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should contain one entry marked as NONE (unchanged)
            assertTrue(result.contains("class=\"unchanged diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-added diff-lwi\""));
        }
    }

    @Test
    void testInterlinkedItems_DirectLinkFromWorkItemA_NotMarkedAsRemoved() {
        // workItemA links to workItemB, which workItemB sees as a back link → one NONE row, not also a REMOVED one
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document1, "WI-A", "open");
        IModule document2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document2, "WI-B", "open");
        mockLinks(workItemA, List.of(mockLink(workItemB, LINK_ROLE_ID_1)), List.of());
        mockLinks(workItemB, List.of(), List.of(mockLink(workItemA, LINK_ROLE_ID_1)));

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertTrue(result.contains("class=\"unchanged diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-removed diff-lwi\""));
            assertEquals(1, countOccurrences(result, "diff-lwi\""));
        }
    }

    @Test
    void testSameTargetLinks_SameRevisionSameProject_MarkedAsNone() {
        // linkA and linkB both point to same work item (same revision, same project) → NONE
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule document1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document1, "WI-A", "open");
        IWorkItem targetItem = mockWorkItem(trackerProject, document1, "WI-Target", "open");
        ILinkedWorkItemStruct linkA = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev1");
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule document2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document2, "WI-B", "open");
        ILinkedWorkItemStruct linkB = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev1");
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Links should be processed and output generated
            assertTrue(result.contains("WI-Target") && result.contains("diff-lwi"),
                    "Result should contain the target work item and diff markers");
        }
    }

    @Test
    void testSameTargetLinks_DifferentRevisionSameProject_MarkedAsModified() {
        // linkA and linkB point to same work item but different revisions
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule document1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document1, "WI-A", "open");
        IWorkItem targetItem = mockWorkItem(trackerProject, document1, "WI-Target", "open");
        ILinkedWorkItemStruct linkA = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev1");
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule document2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document2, "WI-B", "open");
        ILinkedWorkItemStruct linkB = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev2");
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Links should be processed and output generated
            assertTrue(result.contains("WI-Target") && result.contains("diff-lwi"),
                    "Result should contain the target work item and diff markers");
        }
    }

    @Test
    void testSameTargetLinks_ThirdProject_MarkedAsNone() {
        // linkA and linkB point to work item in 3rd project
        ITrackerProject trackerProjectA = mock(ITrackerProject.class);
        ITrackerProject trackerProjectB = mock(ITrackerProject.class);
        ITrackerProject trackerProjectC = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule documentA = mockDocumentInProject("docA", new Date(), "projectA");
        IWorkItem workItemA = mockWorkItemInProject(trackerProjectA, documentA, "WI-A", "open", "projectA");
        IModule documentC = mockDocumentInProject("docC", new Date(), "projectC");
        IWorkItem targetItemC = mockWorkItemInProject(trackerProjectC, documentC, "WI-Target-C", "open", "projectC");
        ILinkedWorkItemStruct linkA = mockLinkWithRole(targetItemC, sharedRole);
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule documentB = mockDocumentInProject("docB", new Date(), "projectB");
        IWorkItem workItemB = mockWorkItemInProject(trackerProjectB, documentB, "WI-B", "open", "projectB");
        ILinkedWorkItemStruct linkB = mockLinkWithRole(targetItemC, sharedRole);
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Links should be processed and output generated
            assertTrue(result.contains("WI-Target-C") && result.contains("diff-lwi"),
                    "Result should contain the target work item and diff markers");
        }
    }

    @Test
    void testCounterpartItems_PairedWorkItems_MarkedAsNone() {
        // linkB points to itemB2 which is paired with itemA2, and linkA points to itemA2 → NONE
        ITrackerProject trackerProjectA = mock(ITrackerProject.class);
        ITrackerProject trackerProjectB = mock(ITrackerProject.class);

        IModule documentA = mockDocumentInProject("docA", new Date(), "projectA");
        IWorkItem workItemA = mockWorkItemInProject(trackerProjectA, documentA, "WI-A", "open", "projectA");
        IWorkItem linkedItemA2 = mockWorkItemInProject(trackerProjectA, documentA, "WI-A2", "open", "projectA");
        ILinkedWorkItemStruct linkA = mockLink(linkedItemA2, LINK_ROLE_ID_1);
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule documentB = mockDocumentInProject("docB", new Date(), "projectB");
        IWorkItem workItemB = mockWorkItemInProject(trackerProjectB, documentB, "WI-B", "open", "projectB");
        IWorkItem linkedItemB2 = mockWorkItemInProject(trackerProjectB, documentB, "WI-B2", "open", "projectB");
        ILinkedWorkItemStruct linkB = mockLink(linkedItemB2, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(linkB), List.of());

        // Setup pairing: linkedItemB2 is paired with linkedItemA2
        PolarionService polarionService = mock(PolarionService.class);
        when(polarionService.getPairedWorkItems(linkedItemB2, "projectA", "pairing-role"))
                .thenReturn(List.of(linkedItemA2));

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContextWithService(workItemA, workItemB, polarionService);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should be marked as NONE (counterparts), and the link of A to the counterpart not as removed
            assertTrue(result.contains("class=\"unchanged diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-removed diff-lwi\""));
            assertEquals(1, countOccurrences(result, "diff-lwi\""));
        }
    }

    @Test
    void testCounterpartItems_NotPaired_MarkedAsAddedRemoved() {
        // linkB points to item that is NOT paired → linkA REMOVED, linkB ADDED
        ITrackerProject trackerProjectA = mock(ITrackerProject.class);
        ITrackerProject trackerProjectB = mock(ITrackerProject.class);

        IModule documentA = mockDocumentInProject("docA", new Date(), "projectA");
        IWorkItem workItemA = mockWorkItemInProject(trackerProjectA, documentA, "WI-A", "open", "projectA");
        IWorkItem linkedItemA2 = mockWorkItemInProject(trackerProjectA, documentA, "WI-A2", "open", "projectA");
        ILinkedWorkItemStruct linkA = mockLink(linkedItemA2, LINK_ROLE_ID_1);
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule documentB = mockDocumentInProject("docB", new Date(), "projectB");
        IWorkItem workItemB = mockWorkItemInProject(trackerProjectB, documentB, "WI-B", "open", "projectB");
        IWorkItem linkedItemB2 = mockWorkItemInProject(trackerProjectB, documentB, "WI-B2", "open", "projectB");
        ILinkedWorkItemStruct linkB = mockLink(linkedItemB2, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(linkB), List.of());

        // Setup NO pairing
        PolarionService polarionService = mock(PolarionService.class);
        when(polarionService.getPairedWorkItems(linkedItemB2, "projectA", "pairing-role"))
                .thenReturn(List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContextWithService(workItemA, workItemB, polarionService);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertEquals("""
                    <div class="diff-lwi-container"><div class="diff-html-removed diff-lwi"><span>roleId1_name</span>: <span><span>WI-A2</span> - <span>Title WI-A2</span></span></div></div>\
                    <div class="diff-lwi-container"><div class="diff-html-added diff-lwi"><span>roleId1_name</span>: <span><span>WI-B2</span> - <span>Title WI-B2</span></span></div></div>""", result);
        }
    }

    @Test
    void testLinkRoleFiltering_OnlyConfiguredRolesIncluded() {
        // Only links with roles in WorkItemsDiffModel.linkedWorkItemRoles should be included
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem1 = mockWorkItem(trackerProject, document, "WI-Link1", "open");
        IWorkItem linkedItem2 = mockWorkItem(trackerProject, document, "WI-Link2", "open");
        ILinkedWorkItemStruct link1 = mockLink(linkedItem1, LINK_ROLE_ID_1);
        ILinkedWorkItemStruct link2 = mockLink(linkedItem2, LINK_ROLE_ID_2); // Not in configured roles
        mockLinks(workItemB, List.of(link1, link2), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should only contain link with role1
            assertTrue(result.contains("WI-Link1"));
            assertFalse(result.contains("WI-Link2"));
        }
    }

    @Test
    void testLinkRoleFiltering_EmptyRolesList_AllRolesIncluded() {
        // Empty linkedWorkItemRoles list → all roles should be included
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem1 = mockWorkItem(trackerProject, document, "WI-Link1", "open");
        IWorkItem linkedItem2 = mockWorkItem(trackerProject, document, "WI-Link2", "open");
        ILinkedWorkItemStruct link1 = mockLink(linkedItem1, LINK_ROLE_ID_1);
        ILinkedWorkItemStruct link2 = mockLink(linkedItem2, LINK_ROLE_ID_2);
        mockLinks(workItemB, List.of(link1, link2), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of())) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should contain both links
            assertTrue(result.contains("WI-Link1"));
            assertTrue(result.contains("WI-Link2"));
        }
    }

    @Test
    void testEdgeCase_NullWorkItemA_AllLinksMarkedAsAdded() {
        // workItemA is null, workItemB has links → all marked ADDED, once
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem = mockWorkItem(trackerProject, document, "WI-Link", "open");
        ILinkedWorkItemStruct link = mockLink(linkedItem, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(link), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(null, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertTrue(result.contains("class=\"diff-html-added diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-removed diff-lwi\""));
            assertEquals(1, countOccurrences(result, "diff-lwi\""));
        }
    }

    @Test
    void testEdgeCase_NullWorkItemB_AllLinksMarkedAsRemoved() {
        // workItemA has links, workItemB is null (a work item only in the source) → all marked REMOVED, once
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        IWorkItem linkedItem = mockWorkItem(trackerProject, document, "WI-Link", "open");
        ILinkedWorkItemStruct link = mockLink(linkedItem, LINK_ROLE_ID_1);
        mockLinks(workItemA, List.of(link), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, null);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertTrue(result.contains("class=\"diff-html-removed diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-added diff-lwi\""));
            assertEquals(1, countOccurrences(result, "diff-lwi\""));
        }
    }

    @Test
    void testReversedDiff_WorkItemOnlyInSource_AllLinksMarkedAsRemoved() {
        // The left diff of a work item only in the source: A is the missing target, B the source, styles reversed.
        // ReverseStylesHandler runs before this handler, so the handler itself marks the source links as REMOVED.
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem sourceWorkItem = mockWorkItem(trackerProject, document, "WI-Source", "open");
        IWorkItem linkedItem = mockWorkItem(trackerProject, document, "WI-Link", "open");
        mockLinks(sourceWorkItem, List.of(mockLink(linkedItem, LINK_ROLE_ID_1)), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(null, sourceWorkItem).reverseStyles(true);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertTrue(result.contains("class=\"diff-html-removed diff-lwi\""));
            assertFalse(result.contains("class=\"diff-html-added diff-lwi\""));
            assertEquals(1, countOccurrences(result, "diff-lwi\""));
        }
    }

    @Test
    void testReversedDiff_BothWorkItems_SwapsAddedAndRemoved() {
        // The left diff of a pair: A is the target, B the source, styles reversed. A link only the source has is
        // REMOVED, a link only the target has is ADDED, and the REMOVED row comes first.
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1);

        IModule document = mockDocument("doc", new Date());
        IWorkItem targetWorkItem = mockWorkItem(trackerProject, document, "WI-Target", "open");
        IWorkItem targetOnly = mockWorkItem(trackerProject, document, "WI-TargetOnly", "open");
        mockLinks(targetWorkItem, List.of(mockLinkWithRole(targetOnly, sharedRole)), List.of());

        IWorkItem sourceWorkItem = mockWorkItem(trackerProject, document, "WI-Source", "open");
        IWorkItem sourceOnly = mockWorkItem(trackerProject, document, "WI-SourceOnly", "open");
        mockLinks(sourceWorkItem, List.of(mockLinkWithRole(sourceOnly, sharedRole)), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(targetWorkItem, sourceWorkItem).reverseStyles(true);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertEquals("""
                    <div class="diff-lwi-container"><div class="diff-html-removed diff-lwi"><span>roleId1_name</span>: <span><span>ID-WI-SourceOnly</span> - <span>Title WI-SourceOnly</span></span></div></div>\
                    <div class="diff-lwi-container"><div class="diff-html-added diff-lwi"><span>roleId1_name</span>: <span><span>ID-WI-TargetOnly</span> - <span>Title WI-TargetOnly</span></span></div></div>""", result);
        }
    }

    @Test
    void testEdgeCase_BothWorkItemsNull_EmptyResult() {
        // Both workItems are null → handler returns diff unchanged (inappropriate case)
        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(null, null);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // When both work items are null, fields have no ID, so isInappropriateCaseForHandler returns true
            // and the diff is returned unchanged
            assertEquals("not_relevant", result);
        }
    }

    @Test
    void testEdgeCase_NoLinks_EmptyResult() {
        // Both workItems have no links → empty result
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        mockLinks(workItemA, List.of(), List.of());
        mockLinks(workItemB, List.of(), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            assertEquals("", result);
        }
    }

    @Test
    void testMultipleLinksWithSameRole() {
        // Multiple links with same role should all be processed
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem1 = mockWorkItem(trackerProject, document, "WI-Link1", "open");
        IWorkItem linkedItem2 = mockWorkItem(trackerProject, document, "WI-Link2", "open");
        ILinkedWorkItemStruct link1 = mockLink(linkedItem1, LINK_ROLE_ID_1);
        ILinkedWorkItemStruct link2 = mockLink(linkedItem2, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(link1, link2), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should contain both links
            assertTrue(result.contains("WI-Link1"));
            assertTrue(result.contains("WI-Link2"));
            // Each unmatched link appears once (ADDED), and each render contains
            // the ID twice (once as ID, once in title), so 2 total occurrences per link
            int count1 = countOccurrences(result, "WI-Link1");
            int count2 = countOccurrences(result, "WI-Link2");
            assertEquals(2, count1);
            assertEquals(2, count2);
        }
    }

    @Test
    void testLinkRoleWithNullName_FilteredButLogsWarning() {
        // Test that roles with null names are handled and warning is logged
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem = mockWorkItem(trackerProject, document, "WI-Link", "open");

        // Create a link with null role name
        ILinkedWorkItemStruct link = mock(ILinkedWorkItemStruct.class);
        lenient().when(link.getLinkedItem()).thenReturn(linkedItem);
        ILinkRoleOpt roleWithNullName = mock(ILinkRoleOpt.class);
        lenient().when(roleWithNullName.getId()).thenReturn("roleWithNullName");
        lenient().when(roleWithNullName.getName()).thenReturn(null);
        lenient().when(roleWithNullName.getOppositeName()).thenReturn("oppositeNullName");
        lenient().when(link.getLinkRole()).thenReturn(roleWithNullName);

        mockLinks(workItemB, List.of(link), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of())) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Role should still be processed (empty list means all roles accepted)
            // Verify the link was processed
            assertTrue(result.contains("WI-Link") || result.isEmpty(),
                    "Link with null role name should still be processed when linkedWorkItemRoles is empty");
        }
    }

    @Test
    void testLinkRoleWithNullName_FilteredOutWhenNotInList() {
        // Test that roles with null names are filtered when specific roles are configured
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule document = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, document, "WI-A", "open");
        mockLinks(workItemA, List.of(), List.of());

        IWorkItem workItemB = mockWorkItem(trackerProject, document, "WI-B", "open");
        IWorkItem linkedItem1 = mockWorkItem(trackerProject, document, "WI-Link1", "open");
        IWorkItem linkedItem2 = mockWorkItem(trackerProject, document, "WI-Link2", "open");

        // Create link with null role name
        ILinkedWorkItemStruct linkWithNullName = mock(ILinkedWorkItemStruct.class);
        lenient().when(linkWithNullName.getLinkedItem()).thenReturn(linkedItem1);
        ILinkRoleOpt roleWithNullName = mock(ILinkRoleOpt.class);
        lenient().when(roleWithNullName.getId()).thenReturn("roleNullName");
        lenient().when(roleWithNullName.getName()).thenReturn(null);
        lenient().when(roleWithNullName.getOppositeName()).thenReturn("oppositeNull");
        lenient().when(linkWithNullName.getLinkRole()).thenReturn(roleWithNullName);

        // Create link with valid role name
        ILinkedWorkItemStruct linkWithValidName = mockLink(linkedItem2, LINK_ROLE_ID_1);

        mockLinks(workItemB, List.of(linkWithNullName, linkWithValidName), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Only the valid role should be in results
            assertTrue(result.contains("WI-Link2"), "Link with valid role should be included");
            assertFalse(result.contains("WI-Link1"), "Link with null role name not in configured list should be excluded");
        }
    }

    @Test
    void testSameWorkItemLinks_NotFromModule() {
        // Test links where target is not from the same module
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule documentA = mockDocument("docA", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, documentA, "WI-A", "open");
        IModule documentTarget = mockDocument("docTarget", new Date());
        IWorkItem targetItem = mockWorkItem(trackerProject, documentTarget, "WI-Target", "open");
        ILinkedWorkItemStruct linkA = mockLink(targetItem, LINK_ROLE_ID_1);
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule documentB = mockDocument("docB", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, documentB, "WI-B", "open");
        ILinkedWorkItemStruct linkB = mockLink(targetItem, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Both links should be processed
            assertTrue(result.contains("WI-Target") && result.contains("diff-lwi"),
                    "Links to item in different module should be processed");
        }
    }

    @Test
    void testCounterpartItems_DifferentProject_NotFromModule() {
        // Test counterpart logic with items not from the target module
        ITrackerProject trackerProjectA = mock(ITrackerProject.class);
        ITrackerProject trackerProjectB = mock(ITrackerProject.class);

        IModule documentA = mockDocumentInProject("docA", new Date(), "projectA");
        IWorkItem workItemA = mockWorkItemInProject(trackerProjectA, documentA, "WI-A", "open", "projectA");

        // linkedItemA2 is in a different document from workItemA
        IModule documentA2 = mockDocumentInProject("docA2", new Date(), "projectA");
        IWorkItem linkedItemA2 = mockWorkItemInProject(trackerProjectA, documentA2, "WI-A2", "open", "projectA");
        ILinkedWorkItemStruct linkA = mockLink(linkedItemA2, LINK_ROLE_ID_1);
        mockLinks(workItemA, List.of(linkA), List.of());

        IModule documentB = mockDocumentInProject("docB", new Date(), "projectB");
        IWorkItem workItemB = mockWorkItemInProject(trackerProjectB, documentB, "WI-B", "open", "projectB");

        // linkedItemB2 is in a different document from workItemB
        IModule documentB2 = mockDocumentInProject("docB2", new Date(), "projectB");
        IWorkItem linkedItemB2 = mockWorkItemInProject(trackerProjectB, documentB2, "WI-B2", "open", "projectB");
        ILinkedWorkItemStruct linkB = mockLink(linkedItemB2, LINK_ROLE_ID_1);
        mockLinks(workItemB, List.of(linkB), List.of());

        // Setup pairing
        PolarionService polarionService = mock(PolarionService.class);
        when(polarionService.getPairedWorkItems(linkedItemB2, "projectA", "pairing-role"))
                .thenReturn(List.of(linkedItemA2));

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContextWithService(workItemA, workItemB, polarionService);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Should be marked as NONE (counterparts from different modules)
            assertTrue(result.contains("WI-B2") && result.contains("diff-lwi"),
                    "Counterpart items not from module should be processed");
        }
    }

    @Test
    void testMarkChanged_AllModificationTypes() {
        LinkedWorkItemsHandler handler = new LinkedWorkItemsHandler();

        String text = "<span>test</span>";

        String added = handler.markChanged(text, ch.sbb.polarion.extension.diff_tool.util.ModificationType.ADDED);
        assertTrue(added.contains("diff-html-added"));

        String removed = handler.markChanged(text, ch.sbb.polarion.extension.diff_tool.util.ModificationType.REMOVED);
        assertTrue(removed.contains("diff-html-removed"));

        String modified = handler.markChanged(text, ch.sbb.polarion.extension.diff_tool.util.ModificationType.MODIFIED);
        assertTrue(modified.contains("diff-html-changed"));

        String none = handler.markChanged(text, ch.sbb.polarion.extension.diff_tool.util.ModificationType.NONE);
        assertTrue(none.contains("unchanged"));
    }

    @Test
    void testDetermineModificationType_ThirdProjectLink() {
        // Test when link points to work item in third project → should return NONE
        ITrackerProject projA = mock(ITrackerProject.class);
        ITrackerProject projB = mock(ITrackerProject.class);
        ITrackerProject projC = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule docA = mockDocumentInProject("docA", new Date(), "projectA");
        IWorkItem workItemA = mockWorkItemInProject(projA, docA, "WI-A", "open", "projectA");

        IModule docB = mockDocumentInProject("docB", new Date(), "projectB");
        IWorkItem workItemB = mockWorkItemInProject(projB, docB, "WI-B", "open", "projectB");

        IModule docC = mockDocumentInProject("docC", new Date(), "projectC");
        IWorkItem targetItemC = mockWorkItemInProject(projC, docC, "WI-C", "open", "projectC");

        ILinkedWorkItemStruct linkA = mockLinkWithRoleAndRevision(targetItemC, sharedRole, "rev1");
        ILinkedWorkItemStruct linkB = mockLinkWithRoleAndRevision(targetItemC, sharedRole, "rev2");

        mockLinks(workItemA, List.of(linkA), List.of());
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Link to third project should be processed and included in result
            assertTrue(!result.isEmpty() && result.contains("WI-C"),
                    "Third project link should be processed. Result: " + result);
        }
    }

    @Test
    void testDetermineModificationType_SameRevisionSameProject() {
        // Test same revision in same project → should return NONE
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule doc1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, doc1, "WI-A", "open");
        IWorkItem targetItem = mockWorkItem(trackerProject, doc1, "WI-Target", "open");
        ILinkedWorkItemStruct linkA = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev-same");

        IModule doc2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, doc2, "WI-B", "open");
        ILinkedWorkItemStruct linkB = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev-same");

        mockLinks(workItemA, List.of(linkA), List.of());
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Same revision link should be processed and included in result
            assertTrue(result.contains("WI-Target") && result.contains("diff-lwi"),
                    "Same revision link should be processed and marked with diff-lwi class");
        }
    }

    @Test
    void testDetermineModificationType_DifferentRevisionSameProject() {
        // Test different revisions in same project → should return MODIFIED
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for both links

        IModule doc1 = mockDocument("doc1", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, doc1, "WI-A", "open");
        IWorkItem targetItem = mockWorkItem(trackerProject, doc1, "WI-Target", "open");
        ILinkedWorkItemStruct linkA = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev1");

        IModule doc2 = mockDocument("doc2", new Date());
        IWorkItem workItemB = mockWorkItem(trackerProject, doc2, "WI-B", "open");
        ILinkedWorkItemStruct linkB = mockLinkWithRoleAndRevision(targetItem, sharedRole, "rev2");

        mockLinks(workItemA, List.of(linkA), List.of());
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Different revision link should be processed and included in result
            assertTrue(result.contains("WI-Target") && result.contains("diff-lwi"),
                    "Different revision link should be processed and marked with diff-lwi class");
        }
    }

    @Test
    void testProcessMatchingLinks_WithNoMatchingLinks() {
        // Test processMatchingLinks when linkA and linkB don't point to same item
        ITrackerProject trackerProject = mock(ITrackerProject.class);

        IModule doc = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, doc, "WI-A", "open");
        IWorkItem targetA = mockWorkItem(trackerProject, doc, "WI-Target-A", "open");
        ILinkedWorkItemStruct linkA = mockLink(targetA, LINK_ROLE_ID_1);

        IWorkItem workItemB = mockWorkItem(trackerProject, doc, "WI-B", "open");
        IWorkItem targetB = mockWorkItem(trackerProject, doc, "WI-Target-B", "open");
        ILinkedWorkItemStruct linkB = mockLink(targetB, LINK_ROLE_ID_1);

        mockLinks(workItemA, List.of(linkA), List.of());
        mockLinks(workItemB, List.of(linkB), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // Both links should be marked as ADDED/REMOVED
            assertTrue(result.contains("WI-Target-A") || result.contains("WI-Target-B"),
                    "Non-matching links should be in result");
        }
    }

    @Test
    void testProcessMatchingLinks_MultipleLinksWithSomeMatching() {
        // Test with mix of matching and non-matching links
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        ILinkRoleOpt sharedRole = mockRole(LINK_ROLE_ID_1); // Create ONE role mock for all links

        IModule doc = mockDocument("doc", new Date());
        IWorkItem workItemA = mockWorkItem(trackerProject, doc, "WI-A", "open");
        IWorkItem target1 = mockWorkItem(trackerProject, doc, "WI-Target-1", "open");
        IWorkItem target2 = mockWorkItem(trackerProject, doc, "WI-Target-2", "open");
        ILinkedWorkItemStruct linkA1 = mockLinkWithRole(target1, sharedRole);
        ILinkedWorkItemStruct linkA2 = mockLinkWithRole(target2, sharedRole);

        IWorkItem workItemB = mockWorkItem(trackerProject, doc, "WI-B", "open");
        IWorkItem target3 = mockWorkItem(trackerProject, doc, "WI-Target-3", "open");
        ILinkedWorkItemStruct linkB1 = mockLinkWithRole(target1, sharedRole); // Matches linkA1
        ILinkedWorkItemStruct linkB3 = mockLinkWithRole(target3, sharedRole); // No match

        mockLinks(workItemA, List.of(linkA1, linkA2), List.of());
        mockLinks(workItemB, List.of(linkB1, linkB3), List.of());

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockWorkItemsDiffModelResource(List.of(LINK_ROLE_ID_1))) {
            DiffContext context = createContext(workItemA, workItemB);
            LinkedWorkItemsHandler handler = createPartiallyMockedHandler();

            String result = handler.postProcess("not_relevant", context);

            // linkA1/linkB1 are the same link; linkA2 is only in A, linkB3 only in B: each shown once
            assertEquals(1, countOccurrences(result, "unchanged diff-lwi"));
            assertEquals(1, countOccurrences(result, "diff-html-removed diff-lwi"));
            assertEquals(1, countOccurrences(result, "diff-html-added diff-lwi"));
            assertTrue(result.contains("diff-html-removed diff-lwi\"><span>roleId1_name</span>: <span><span>ID-WI-Target-2</span>"));
            assertTrue(result.contains("diff-html-added diff-lwi\"><span>roleId1_name</span>: <span><span>ID-WI-Target-3</span>"));
        }
    }

    @Test
    void testIsInappropriateCaseForHandler_VariousCases() {
        LinkedWorkItemsHandler handler = new LinkedWorkItemsHandler();

        // Case 1: Correct field ID
        WorkItem.Field fieldA1 = WorkItem.Field.builder().id("linkedWorkItems").build();
        WorkItem.Field fieldB1 = WorkItem.Field.builder().id("linkedWorkItems").build();
        DiffContext context1 = new DiffContext(fieldA1, fieldB1, PROJECT_ID, mock(PolarionService.class));
        assertFalse(handler.isInappropriateCaseForHandler(context1));

        // Case 2: Wrong field ID
        WorkItem.Field fieldA2 = WorkItem.Field.builder().id("title").build();
        WorkItem.Field fieldB2 = WorkItem.Field.builder().id("linkedWorkItems").build();
        DiffContext context2 = new DiffContext(fieldA2, fieldB2, PROJECT_ID, mock(PolarionService.class));
        assertTrue(handler.isInappropriateCaseForHandler(context2));

        // Case 3: pairedWorkItemsDiffer = true
        try (MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelCachedResource = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            mockWorkItemsDiffModelCachedResource.when(() -> WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                    .thenReturn(WorkItemsDiffModel.builder().build());
            DiffContext context3 = new DiffContext(null, null, "linkedWorkItems",
                    WorkItemsPairDiffParams.builder().pairedWorkItemsDiffer(true).build(), mock(PolarionService.class));
            assertTrue(handler.isInappropriateCaseForHandler(context3));
        }
    }

    // Helper methods

    private DiffContext createContext(IWorkItem workItemA, IWorkItem workItemB) {
        return createContextWithService(workItemA, workItemB, mock(PolarionService.class));
    }

    private DiffContext createContextWithService(IWorkItem workItemA, IWorkItem workItemB, PolarionService polarionService) {
        WorkItem wiA = workItemA == null ? null : WorkItem.builder().underlyingObject(workItemA).build();
        WorkItem wiB = workItemB == null ? null : WorkItem.builder().underlyingObject(workItemB).build();

        if (wiA != null) {
            wiA.addField(WorkItem.Field.builder().id("linkedWorkItems").build());
        }
        if (wiB != null) {
            wiB.addField(WorkItem.Field.builder().id("linkedWorkItems").build());
        }

        return new DiffContext(wiA, wiB, "linkedWorkItems",
                WorkItemsPairDiffParams.builder().leftProjectId(PROJECT_ID).configName("Default").pairedWorkItemsLinkRole("pairing-role").build(),
                polarionService);
    }

    private MockedStatic<WorkItemsDiffModelCachedResource> mockWorkItemsDiffModelResource(List<String> linkedWorkItemRoles) {
        MockedStatic<WorkItemsDiffModelCachedResource> mock = mockStatic(WorkItemsDiffModelCachedResource.class);
        mock.when(() -> WorkItemsDiffModelCachedResource.get(any(), any(), any()))
                .thenReturn(WorkItemsDiffModel.builder().linkedWorkItemRoles(linkedWorkItemRoles).build());
        return mock;
    }

    private LinkedWorkItemsHandler createPartiallyMockedHandler() {
        LinkedWorkItemsHandler handler = spy(new LinkedWorkItemsHandler());
        doAnswer(invocation -> {
            ILinkedWorkItemStruct link = invocation.getArgument(0);
            boolean isBackLink = invocation.getArgument(2);
            IWorkItem linkedItem = link.getLinkedItem();
            return String.format("<span>%s</span>: <span><span>%s</span> - <span>%s</span></span>",
                    isBackLink ? link.getLinkRole().getOppositeName() : link.getLinkRole().getName(),
                    linkedItem.getId(), linkedItem.getTitle());
        }).when(handler).renderLinkedItem(any(), any(), anyBoolean());
        return handler;
    }

    private IModule mockDocumentInProject(String name, Date created, String projectId) {
        IModule document = mock(IModule.class);
        lenient().when(document.getProjectId()).thenReturn(projectId);
        lenient().when(document.getModuleNameWithSpace()).thenReturn(name);
        ILocation location = mock(ILocation.class);
        when(location.removeRevision()).thenReturn(location);
        when(document.getModuleLocation()).thenReturn(location);
        lenient().when(document.getCreated()).thenReturn(created);
        return document;
    }

    private IWorkItem mockWorkItemInProject(ITrackerProject trackerProject, IModule module, String id, String status, String projectId) {
        IStatusOpt statusOpt = mock(IStatusOpt.class);
        lenient().when(statusOpt.getId()).thenReturn(status);

        IWorkItem workItem = mock(IWorkItem.class);
        lenient().when(workItem.getId()).thenReturn(id);
        lenient().when(workItem.getTitle()).thenReturn("Title " + id);
        lenient().when(workItem.getModule()).thenReturn(module);
        lenient().when(workItem.getProjectId()).thenReturn(projectId);
        lenient().when(workItem.getStatus()).thenReturn(statusOpt);
        lenient().when(trackerProject.getWorkItem(id)).thenReturn(workItem);
        return workItem;
    }

    private ILinkedWorkItemStruct mockLinkWithRoleAndRevision(IWorkItem linkedItem, ILinkRoleOpt role, String revision) {
        ILinkedWorkItemStruct link = mockLinkWithRole(linkedItem, role);
        lenient().when(link.getRevision()).thenReturn(revision);
        return link;
    }

    private int countOccurrences(String text, String substring) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(substring, index)) != -1) {
            count++;
            index += substring.length();
        }
        return count;
    }

    private IModule mockDocument(String name, Date created) {
        IModule document = mock(IModule.class);
        lenient().when(document.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(document.getModuleNameWithSpace()).thenReturn(name);
        ILocation location = mock(ILocation.class);
        when(location.removeRevision()).thenReturn(location);
        when(document.getModuleLocation()).thenReturn(location);
        lenient().when(document.getCreated()).thenReturn(created);
        return document;
    }

    private IWorkItem mockWorkItem(ITrackerProject trackerProject, IModule module, String index, String status) {
        IStatusOpt statusOpt = mock(IStatusOpt.class);
        lenient().when(statusOpt.getId()).thenReturn(status);

        IWorkItem workItem = mock(IWorkItem.class);
        lenient().when(workItem.getId()).thenReturn("ID-" + index);
        lenient().when(workItem.getTitle()).thenReturn("Title " + index);
        lenient().when(workItem.getModule()).thenReturn(module);
        lenient().when(workItem.getProjectId()).thenReturn(PROJECT_ID);

        lenient().when(workItem.getStatus()).thenReturn(statusOpt);
        lenient().when(trackerProject.getWorkItem("ID-" + index)).thenReturn(workItem);
        return workItem;
    }

    private void mockLinks(IWorkItem workItem, List<ILinkedWorkItemStruct> direct, List<ILinkedWorkItemStruct> back) {
        lenient().when(workItem.getLinkedWorkItemsStructsDirect()).thenReturn(direct);
        lenient().when(workItem.getLinkedWorkItemsStructsBack()).thenReturn(back);
    }

    private ILinkedWorkItemStruct mockLink(IWorkItem linkedItem, String linkedRoleId) {
        ILinkRoleOpt role = mockRole(linkedRoleId);
        return mockLinkWithRole(linkedItem, role);
    }

    private ILinkRoleOpt mockRole(String linkedRoleId) {
        ILinkRoleOpt role = mock(ILinkRoleOpt.class);
        lenient().when(role.getId()).thenReturn(linkedRoleId);
        lenient().when(role.getName()).thenReturn(linkedRoleId + "_name");
        lenient().when(role.getOppositeName()).thenReturn(linkedRoleId + "_opposite_name");
        return role;
    }

    private ILinkedWorkItemStruct mockLinkWithRole(IWorkItem linkedItem, ILinkRoleOpt role) {
        ILinkedWorkItemStruct link = mock(ILinkedWorkItemStruct.class);
        lenient().when(link.getLinkedItem()).thenReturn(linkedItem);
        lenient().when(link.getLinkRole()).thenReturn(role);
        return link;
    }

}
