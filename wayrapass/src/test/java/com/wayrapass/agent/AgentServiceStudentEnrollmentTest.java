package com.wayrapass.agent;

import com.wayrapass.agent.dto.ChatRequest;
import com.wayrapass.agent.dto.EnrollmentSummary;
import com.wayrapass.agent.dto.RouteSummary;
import com.wayrapass.agent.dto.StopSummary;
import com.wayrapass.agent.tools.WayriaCoordinatorTools;
import com.wayrapass.agent.tools.WayriaEnrollmentTools;
import com.wayrapass.agent.tools.WayriaReassignmentTools;
import com.wayrapass.agent.tools.WayriaTools;
import com.wayrapass.model.Role;
import com.wayrapass.model.User;
import com.wayrapass.repository.AiActionRequestRepository;
import com.wayrapass.security.CurrentUser;
import com.wayrapass.service.PunctualityAnalyticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AgentServiceStudentEnrollmentTest {
    @Mock private ChatClient studentFamilyChatClient;
    @Mock private ChatClient coordinatorChatClient;
    @Mock private CurrentUser currentUser;
    @Mock private WayriaTools tools;
    @Mock private WayriaCoordinatorTools coordinatorTools;
    @Mock private WayriaReassignmentTools reassignmentTools;
    @Mock private WayriaEnrollmentTools enrollmentTools;
    @Mock private AiActionRequestRepository aiActions;
    @Mock private PunctualityAnalyticsService analytics;

    private AgentService service;
    private final EnrollmentSummary current = new EnrollmentSummary(10L, 1L, "UPC-MON-SMI-01", "San Miguel a UPC",
            11L, "Plaza San Miguel");

    @BeforeEach
    void setUp() {
        service = new AgentService(studentFamilyChatClient, coordinatorChatClient, currentUser, tools,
                coordinatorTools, reassignmentTools, enrollmentTools, aiActions, analytics);
        User student = new User();
        student.setId(9L);
        student.setRole(Role.STUDENT);
        lenient().when(currentUser.require()).thenReturn(student);
    }

    @Test
    void stopChangeUsesCurrentEnrollmentThenOnlyWritesAfterExplicitConfirmation() {
        when(enrollmentTools.currentEnrollment()).thenReturn(current);
        when(enrollmentTools.eligibleStops(1L)).thenReturn(List.of(
                new StopSummary(12L, "Paradero B", "Av. B", 2),
                new StopSummary(13L, "Paradero C", "Av. C", 3)));
        EnrollmentSummary updated = new EnrollmentSummary(11L, 1L, "UPC-MON-SMI-01", "San Miguel a UPC", 13L, "Paradero C");
        when(enrollmentTools.confirmEnrollmentChange(1L, 13L)).thenReturn(updated);

        var options = service.chat(new ChatRequest("Quiero cambiar mi paradero de embarque"));
        var proposal = service.chat(new ChatRequest("El segundo"));

        assertThat(options.message()).contains("Paradero B", "Paradero C");
        assertThat(proposal.message()).contains("¿Confirmas", "Paradero C");
        verify(enrollmentTools, never()).confirmEnrollmentChange(anyLong(), anyLong());

        var confirmed = service.chat(new ChatRequest("Sí, confirma el cambio"));
        assertThat(confirmed.message()).contains("se actualizó correctamente", "Paradero C");
        verify(enrollmentTools).confirmEnrollmentChange(1L, 13L);
    }

    @Test
    void routeChangeRequiresANewStopBeforeItCanBeConfirmed() {
        RouteSummary routeA = new RouteSummary(2L, "UPC-MON-SUR-01", "Surco a UPC", "Surco", "UPC", "UPC", "Monterrico");
        RouteSummary routeB = new RouteSummary(3L, "UPC-MON-LIN-01", "Lince a UPC", "Lince", "UPC", "UPC", "Monterrico");
        StopSummary stop = new StopSummary(31L, "Paradero Lince", "Av. Arequipa", 1);
        when(enrollmentTools.currentEnrollment()).thenReturn(current);
        when(enrollmentTools.eligibleRoutes()).thenReturn(List.of(routeA, routeB));
        when(enrollmentTools.eligibleStops(3L)).thenReturn(List.of(stop));
        when(enrollmentTools.confirmEnrollmentChange(3L, 31L)).thenReturn(
                new EnrollmentSummary(11L, 3L, routeB.code(), routeB.name(), 31L, stop.name()));

        var routes = service.chat(new ChatRequest("Quiero cambiar mi ruta"));
        var stops = service.chat(new ChatRequest("La segunda"));
        var proposal = service.chat(new ChatRequest("Paradero Lince"));

        assertThat(routes.message()).contains("UPC-MON-SUR-01", "UPC-MON-LIN-01");
        assertThat(stops.message()).contains("Paradero Lince");
        assertThat(proposal.message()).contains("UPC-MON-LIN-01", "Paradero Lince", "¿Confirmas");
        verify(enrollmentTools, never()).confirmEnrollmentChange(anyLong(), anyLong());

        service.chat(new ChatRequest("Sí, confirma el cambio"));
        verify(enrollmentTools).confirmEnrollmentChange(3L, 31L);
    }

    @Test
    void cancellationDoesNotWriteAndAStudentWithoutEnrollmentGetsAControlledMessage() {
        when(enrollmentTools.currentEnrollment()).thenReturn(null);
        var absent = service.chat(new ChatRequest("Quiero cambiar mi ruta"));
        assertThat(absent.message()).isEqualTo("No tienes una inscripción vigente para modificar.");

        when(enrollmentTools.currentEnrollment()).thenReturn(current);
        when(enrollmentTools.eligibleStops(1L)).thenReturn(List.of(new StopSummary(12L, "Paradero B", "Av. B", 2)));
        service.chat(new ChatRequest("Quiero cambiar mi paradero"));
        var cancelled = service.chat(new ChatRequest("Cancela el cambio"));

        assertThat(cancelled.message()).contains("cancelado");
        verify(enrollmentTools, never()).confirmEnrollmentChange(anyLong(), anyLong());
    }

    @Test
    void currentEnrollmentIsNotReadOnlyBecauseTheLifecycleLookupUsesAPessimisticLock() throws Exception {
        Transactional transaction = WayriaEnrollmentTools.class.getMethod("currentEnrollment")
                .getAnnotation(Transactional.class);

        assertThat(transaction).isNotNull();
        assertThat(transaction.readOnly()).isFalse();
    }
}
