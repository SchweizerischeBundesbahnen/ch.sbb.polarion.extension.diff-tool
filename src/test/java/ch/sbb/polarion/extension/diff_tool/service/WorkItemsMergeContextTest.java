package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LinkRoleDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.Project;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class WorkItemsMergeContextTest {
    private Project leftProject;
    private Project rightProject;
    private MergeDirection leftToRight;
    private MergeDirection rightToLeft;
    private WorkItemsDiffModel workItemsDiffModel;
    private final String linkRole = "testRole";
    private final LinkRoleDirection linkRoleDirection = LinkRoleDirection.DIRECT;

    @BeforeEach
    void setUp() {
        leftProject = mock(Project.class);
        rightProject = mock(Project.class);
        workItemsDiffModel = mock(WorkItemsDiffModel.class);
        leftToRight = MergeDirection.LEFT_TO_RIGHT;
        rightToLeft = MergeDirection.RIGHT_TO_LEFT;
    }

    @Test
    void testGetSourceProjectLeftToRight() {
        WorkItemsMergeContext context = new WorkItemsMergeContext(leftProject, rightProject, leftToRight, linkRole, linkRoleDirection, workItemsDiffModel, false);
        assertEquals(leftProject, context.getSourceProject());
    }

    @Test
    void testGetSourceProjectRightToLeft() {
        WorkItemsMergeContext context = new WorkItemsMergeContext(leftProject, rightProject, rightToLeft, linkRole, linkRoleDirection, workItemsDiffModel, false);
        assertEquals(rightProject, context.getSourceProject());
    }

    @Test
    void testGetTargetProjectLeftToRight() {
        WorkItemsMergeContext context = new WorkItemsMergeContext(leftProject, rightProject, leftToRight, linkRole, linkRoleDirection, workItemsDiffModel, false);
        assertEquals(rightProject, context.getTargetProject());
    }

    @Test
    void testGetTargetProjectRightToLeft() {
        WorkItemsMergeContext context = new WorkItemsMergeContext(leftProject, rightProject, rightToLeft, linkRole, linkRoleDirection, workItemsDiffModel, false);
        assertEquals(leftProject, context.getTargetProject());
    }
}
