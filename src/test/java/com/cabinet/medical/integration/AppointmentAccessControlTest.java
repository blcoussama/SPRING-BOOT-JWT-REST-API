package com.cabinet.medical.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Tests d'attaque IDOR : un utilisateur authentifié tente d'agir sur les données d'un autre.
 * Avant correction, chacune de ces requêtes réussissait.
 */
class AppointmentAccessControlTest extends AbstractIntegrationTest {

    private Account doctorA;
    private Account doctorB;
    private Account patientA;
    private Account patientB;
    private LocalDate date;
    private long appointmentOfA;

    @BeforeEach
    void setUp() throws Exception {
        doctorA = createDoctor("dr.a@cabinet.test");
        doctorB = createDoctor("dr.b@cabinet.test");
        patientA = registerPatient("patient.a@test.local");
        patientB = registerPatient("patient.b@test.local");
        date = nextWeekTuesday();
        createSlot(doctorA, date);
        appointmentOfA = bookOk(patientA, doctorA, date, "09:00:00");
    }

    @Test
    @DisplayName("Le patient B reçoit 403 en lisant le rendez-vous du patient A")
    void patientCannotReadOthersAppointment() throws Exception {
        assertThat(status(getAs("/api/appointments/" + appointmentOfA, patientB))).isEqualTo(403);
        assertThat(status(getAs("/api/appointments/" + appointmentOfA, patientA))).isEqualTo(200);
    }

    @Test
    @DisplayName("Le patient B reçoit 403 en listant les rendez-vous du patient A")
    void patientCannotListOthersAppointments() throws Exception {
        MvcResult result = getAs("/api/appointments/patient/" + patientA.patientId(), patientB);
        assertThat(status(result)).isEqualTo(403);
        assertThat(json(result).get("message").asText()).isEqualTo("Accès refusé");
    }

    @Test
    @DisplayName("GET /api/appointments (tous les rendez-vous) est réservé à l'administrateur")
    void onlyAdminListsAllAppointments() throws Exception {
        assertThat(status(getAs("/api/appointments", patientA))).isEqualTo(403);
        assertThat(status(getAs("/api/appointments", doctorA))).isEqualTo(403);
        MvcResult asAdmin = getAs("/api/appointments", admin());
        assertThat(status(asAdmin)).isEqualTo(200);
        assertThat(json(asAdmin)).hasSize(1);
    }

    @Test
    @DisplayName("/api/appointments/me ne renvoie que les rendez-vous de l'utilisateur connecté")
    void meReturnsOnlyOwnAppointments() throws Exception {
        assertThat(json(getAs("/api/appointments/me", patientA))).hasSize(1);
        assertThat(json(getAs("/api/appointments/me", patientB))).isEmpty();
        assertThat(json(getAs("/api/appointments/me", doctorA))).hasSize(1);
        assertThat(json(getAs("/api/appointments/me", doctorB))).isEmpty();
    }

    @Test
    @DisplayName("Le patient B ne peut pas réserver au nom du patient A (patientId ignoré)")
    void patientIdQueryParameterIsIgnored() throws Exception {
        MvcResult result = perform(jsonPost("/api/appointments?patientId=" + patientA.patientId(), Map.of(
                "doctorId", doctorA.doctorId(), "dateTime", date + "T10:00:00")), patientB.token());
        assertThat(status(result)).isEqualTo(201);
        assertThat(json(result).get("patientId").asLong()).isEqualTo(patientB.patientId());
    }

    @Test
    @DisplayName("Un médecin ne peut pas prendre de rendez-vous (réservé aux patients)")
    void doctorCannotBook() throws Exception {
        assertThat(status(book(doctorB, doctorA, date, "10:00:00"))).isEqualTo(403);
    }

    @Test
    @DisplayName("Le patient B reçoit 403 en annulant le rendez-vous du patient A")
    void patientCannotCancelOthersAppointment() throws Exception {
        MvcResult result = perform(jsonPost("/api/appointments/" + appointmentOfA + "/cancel", Map.of()),
                patientB.token());
        assertThat(status(result)).isEqualTo(403);
        assertThat(json(getAs("/api/appointments/" + appointmentOfA, patientA)).get("status").asText())
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("Un patient ne peut pas confirmer un rendez-vous, même le sien")
    void patientCannotConfirm() throws Exception {
        assertThat(status(perform(post("/api/appointments/" + appointmentOfA + "/confirm"), patientA.token())))
                .isEqualTo(403);
    }

    @Test
    @DisplayName("Le médecin B reçoit 403 sur les rendez-vous du médecin A (lecture, liste, confirmation, annulation)")
    void doctorCannotTouchAnotherDoctorsAppointments() throws Exception {
        assertThat(status(getAs("/api/appointments/" + appointmentOfA, doctorB))).isEqualTo(403);
        assertThat(status(getAs("/api/appointments/doctor/" + doctorA.doctorId(), doctorB))).isEqualTo(403);
        assertThat(status(perform(post("/api/appointments/" + appointmentOfA + "/confirm"), doctorB.token())))
                .isEqualTo(403);
        assertThat(status(perform(jsonPost("/api/appointments/" + appointmentOfA + "/cancel", Map.of()),
                doctorB.token()))).isEqualTo(403);
        assertThat(status(getAs("/api/appointments/doctor/" + doctorA.doctorId(), doctorA))).isEqualTo(200);
    }

    @Test
    @DisplayName("cancelledBy est déduit du rôle : un paramètre cancelledBy envoyé par le client est ignoré")
    void cancelledByIsDerivedFromRole() throws Exception {
        MvcResult result = perform(jsonPost("/api/appointments/" + appointmentOfA + "/cancel?cancelledBy=PATIENT",
                Map.of("cancellationReason", "Absence du médecin")), doctorA.token());
        assertThat(status(result)).isEqualTo(200);
        JsonNode body = json(result);
        assertThat(body.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(body.get("cancelledBy").asText()).isEqualTo("DOCTOR");
    }

    @Test
    @DisplayName("Le médecin B reçoit 403 en modifiant ou supprimant un créneau du médecin A")
    void doctorCannotModifyAnotherDoctorsSlot() throws Exception {
        long slotOfA = json(getAs("/api/timeslots/doctor/" + doctorA.doctorId(), doctorA)).get(0).get("id").asLong();
        String body = objectMapper.writeValueAsString(Map.of(
                "dayOfWeek", "FRIDAY", "startTime", "14:00", "endTime", "16:00"));
        assertThat(status(perform(put("/api/timeslots/" + slotOfA).contentType("application/json").content(body),
                doctorB.token()))).isEqualTo(403);
        assertThat(status(perform(delete("/api/timeslots/" + slotOfA), doctorB.token()))).isEqualTo(403);
    }

    @Test
    @DisplayName("Un médecin crée toujours ses créneaux à son nom (doctorId du corps ignoré)")
    void doctorIdInSlotBodyIsIgnoredForDoctors() throws Exception {
        MvcResult result = perform(jsonPost("/api/timeslots", Map.of("doctorId", doctorA.doctorId(),
                "dayOfWeek", "MONDAY", "startTime", "14:00", "endTime", "15:00")), doctorB.token());
        assertThat(status(result)).isEqualTo(201);
        assertThat(json(result).get("doctorId").asLong()).isEqualTo(doctorB.doctorId());
    }

    @Test
    @DisplayName("Un patient ne peut pas créer de créneau ; l'administrateur doit préciser le médecin")
    void slotCreationRoles() throws Exception {
        Map<String, Object> slot = Map.of("dayOfWeek", "MONDAY", "startTime", "14:00", "endTime", "15:00");
        assertThat(status(perform(jsonPost("/api/timeslots", slot), patientA.token()))).isEqualTo(403);
        assertThat(status(perform(jsonPost("/api/timeslots", slot), admin().token()))).isEqualTo(400);
        Map<String, Object> withDoctor = Map.of("doctorId", doctorB.doctorId(), "dayOfWeek", "MONDAY",
                "startTime", "14:00", "endTime", "15:00");
        assertThat(status(perform(jsonPost("/api/timeslots", withDoctor), admin().token()))).isEqualTo(201);
    }

    @Test
    @DisplayName("Les routes d'administration renvoient 403 JSON à un patient")
    void adminRoutesForbiddenForPatient() throws Exception {
        MvcResult users = getAs("/api/users", patientA);
        assertThat(status(users)).isEqualTo(403);
        assertThat(json(users).get("status").asInt()).isEqualTo(403);
        assertThat(status(getAs("/api/admin/dashboard", patientA))).isEqualTo(403);
        assertThat(status(getAs("/api/admin/dashboard", admin()))).isEqualTo(200);
    }

    private static int status(MvcResult result) {
        return result.getResponse().getStatus();
    }
}
