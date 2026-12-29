package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.delivery.constants.DeliveryEventAction;
import cn.cordys.crm.delivery.domain.DeliveryEvent;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DeliveryEventServiceTest {

    private final DeliveryEventService service = new DeliveryEventService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryEvent> eventMapper = mock(BaseMapper.class);
    private MockedStatic<IDGenerator> idGenerator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "eventMapper", eventMapper);
        idGenerator = mockStatic(IDGenerator.class);
    }

    @AfterEach
    void tearDown() {
        idGenerator.close();
    }

    @Test
    void recordProjectCreatedWritesActiveStateEvent() {
        idGenerator.when(IDGenerator::nextStr).thenReturn("evt-1");

        service.recordProjectCreated("org", "proj-1", "owner", 1000L);

        DeliveryEvent saved = captureSingleInsert();
        assertEquals("evt-1", saved.getId());
        assertEquals("org", saved.getOrganizationId());
        assertEquals("proj-1", saved.getProjectId());
        assertNull(saved.getMilestoneId());
        assertNull(saved.getRevisionId());
        assertEquals("owner", saved.getActorId());
        assertEquals("PROJECT_CREATED", saved.getAction());
        assertNull(saved.getBeforeState());
        assertEquals("ACTIVE", saved.getAfterState());
        assertNull(saved.getRequestId());
        assertNull(saved.getDetail());
        assertEquals(1000L, saved.getCreateTime());
        assertEquals(1000L, saved.getUpdateTime());
        assertEquals("owner", saved.getCreateUser());
        assertEquals("owner", saved.getUpdateUser());
    }

    @Test
    void recordMilestoneCreatedWritesOpenStateEventWithMilestoneId() {
        idGenerator.when(IDGenerator::nextStr).thenReturn("evt-2");

        service.recordMilestoneCreated("org", "proj-1", "ms-1", "owner", 2000L);

        DeliveryEvent saved = captureSingleInsert();
        assertEquals("evt-2", saved.getId());
        assertEquals("proj-1", saved.getProjectId());
        assertEquals("ms-1", saved.getMilestoneId());
        assertNull(saved.getRevisionId());
        assertEquals("MILESTONE_CREATED", saved.getAction());
        assertNull(saved.getBeforeState());
        assertEquals("OPEN", saved.getAfterState());
        assertNull(saved.getDetail());
        assertEquals(2000L, saved.getCreateTime());
    }

    @Test
    void recordMemberChangesWritesOneEventPerChangeWithJsonDetail() {
        idGenerator.when(IDGenerator::nextStr).thenReturn("evt-3", "evt-4", "evt-5");
        List<DeliveryEventService.MemberChange> changes = List.of(
                DeliveryEventService.MemberChange.added("u-1", "DELIVERER"),
                DeliveryEventService.MemberChange.removed("u-2", "REVIEWER"),
                DeliveryEventService.MemberChange.roleChanged("u-3", "DELIVERER", "REVIEWER"));

        service.recordMemberChanges("org", "proj-1", "owner", changes, 3000L);

        ArgumentCaptor<DeliveryEvent> captor = ArgumentCaptor.forClass(DeliveryEvent.class);
        verify(eventMapper, times(3)).insert(captor.capture());
        List<DeliveryEvent> saved = captor.getAllValues();
        assertEquals(List.of("evt-3", "evt-4", "evt-5"), saved.stream().map(DeliveryEvent::getId).toList());
        assertEquals(List.of("MEMBER_ADDED", "MEMBER_REMOVED", "MEMBER_ROLE_CHANGED"),
                saved.stream().map(DeliveryEvent::getAction).toList());
        assertEquals("{\"userId\":\"u-1\",\"role\":\"DELIVERER\"}", saved.get(0).getDetail());
        assertEquals("{\"userId\":\"u-2\",\"role\":\"REVIEWER\"}", saved.get(1).getDetail());
        assertEquals("{\"userId\":\"u-3\",\"fromRole\":\"DELIVERER\",\"toRole\":\"REVIEWER\"}",
                saved.get(2).getDetail());
        for (DeliveryEvent event : saved) {
            assertEquals("org", event.getOrganizationId());
            assertEquals("proj-1", event.getProjectId());
            assertNull(event.getMilestoneId());
            assertNull(event.getRevisionId());
            assertEquals("owner", event.getActorId());
            assertNull(event.getBeforeState());
            assertNull(event.getAfterState());
            assertNull(event.getRequestId());
            assertEquals(3000L, event.getCreateTime());
            assertEquals(3000L, event.getUpdateTime());
            assertEquals("owner", event.getCreateUser());
            assertEquals("owner", event.getUpdateUser());
        }
    }

    @Test
    void recordMemberChangesSkipsEmptyOrNullRosterDiff() {
        service.recordMemberChanges("org", "proj-1", "owner", null, 4000L);
        service.recordMemberChanges("org", "proj-1", "owner", List.of(), 4000L);

        verifyNoInteractions(eventMapper);
    }

    @Test
    void recordWritesCommandFieldsForSubmitAndDecisionEvents() {
        idGenerator.when(IDGenerator::nextStr).thenReturn("evt-6");

        service.record("org", "proj-1", "ms-1", "rev-1", "reviewer", DeliveryEventAction.DECISION_REJECTED,
                "IN_REVIEW", "CHANGES_REQUESTED", "req-12345678", "{\"reason\":\"日期错误\"}", 5000L);

        DeliveryEvent saved = captureSingleInsert();
        assertEquals("evt-6", saved.getId());
        assertEquals("proj-1", saved.getProjectId());
        assertEquals("ms-1", saved.getMilestoneId());
        assertEquals("rev-1", saved.getRevisionId());
        assertEquals("reviewer", saved.getActorId());
        assertEquals("DECISION_REJECTED", saved.getAction());
        assertEquals("IN_REVIEW", saved.getBeforeState());
        assertEquals("CHANGES_REQUESTED", saved.getAfterState());
        assertEquals("req-12345678", saved.getRequestId());
        assertEquals("{\"reason\":\"日期错误\"}", saved.getDetail());
        assertEquals(5000L, saved.getCreateTime());
        assertEquals("reviewer", saved.getCreateUser());
    }

    @Test
    void recordRevisionSubmittedFillsRevisionStateAndRequestId() {
        idGenerator.when(IDGenerator::nextStr).thenReturn("evt-7");

        service.recordRevisionSubmitted("org", "proj-1", "ms-1", "rev-1", "deliverer", "CHANGES_REQUESTED",
                "IN_REVIEW", "req-12345678", 6000L);

        DeliveryEvent saved = captureSingleInsert();
        assertEquals("evt-7", saved.getId());
        assertEquals("org", saved.getOrganizationId());
        assertEquals("proj-1", saved.getProjectId());
        assertEquals("ms-1", saved.getMilestoneId());
        assertEquals("rev-1", saved.getRevisionId());
        assertEquals("deliverer", saved.getActorId());
        assertEquals("REVISION_SUBMITTED", saved.getAction());
        assertEquals("CHANGES_REQUESTED", saved.getBeforeState());
        assertEquals("IN_REVIEW", saved.getAfterState());
        assertEquals("req-12345678", saved.getRequestId());
        assertNull(saved.getDetail());
        assertEquals(6000L, saved.getCreateTime());
        assertEquals("deliverer", saved.getCreateUser());
    }

    private DeliveryEvent captureSingleInsert() {
        ArgumentCaptor<DeliveryEvent> captor = ArgumentCaptor.forClass(DeliveryEvent.class);
        verify(eventMapper).insert(captor.capture());
        verify(eventMapper, never()).updateById(any(DeliveryEvent.class));
        return captor.getValue();
    }
}
