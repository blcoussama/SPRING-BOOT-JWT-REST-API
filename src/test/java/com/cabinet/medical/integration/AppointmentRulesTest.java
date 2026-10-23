package com.cabinet.medical.integration;

import com.cabinet.medical.dto.request.CreateAppointmentRequest;
import com.cabinet.medical.entity.User;
import com.cabinet.medical.security.AuthenticatedUser;
import com.cabinet.medical.service.AppointmentService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Règles métier des rendez-vous et des créneaux (service + API, vraie base PostgreSQL). */
class AppointmentRulesTest extends AbstractIntegrationTest {

    @Autowired
    private AppointmentService appointmentService;

    private Account doctor;
    private Account patient;
    private Account otherPatient;
    private LocalDate date;

    @BeforeEach
    void setUp() throws Exception {
        doctor = createDoctor("dr.regles@cabinet.test");
        patient = registerPatient("regles.1@test.local");
        otherPatient = registerPatient("regles.2@test.local");
        date = nextWeekTuesday();
        createSlot(doctor, date); // mardi 09:00-12:00 => 09:00 ... 11:30
    }

    @Test
    @DisplayName("Heures disponibles : grille du créneau moins les heures prises")
    void availableTimesExcludeTakenHours() throws Exception {
        assertThat(availableTimes(date)).hasSize(6).first().isEqualTo("09:00:00");
        bookOk(patient, doctor, date, "09:30:00");
        List<String> times = availableTimes(date);
        assertThat(times).hasSize(5).doesNotContain("09:30:00").contains("09:00:00", "11:30:00");
    }

    @Test
    @DisplayName("Heures disponibles : aucune pour une date passée ou un jour sans créneau")
    void noAvailableTimesInThePastOrWithoutSlot() throws Exception {
        assertThat(availableTimes(date.minusWeeks(3))).isEmpty();
        assertThat(availableTimes(date.plusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("Une heure libérée par une annulation est de nouveau réservable")
    void cancelledHourCanBeBookedAgain() throws Exception {
        long first = bookOk(patient, doctor, date, "10:00:00");
        assertThat(status(perform(jsonPost("/api/appointments/" + first + "/cancel", Map.of()), patient.token())))
                .isEqualTo(200);
        assertThat(availableTimes(date)).contains("10:00:00");
        assertThat(status(book(otherPatient, doctor, date, "10:00:00"))).isEqualTo(201);
    }

    @Test
    @DisplayName("Double réservation de la même heure => 409")
    void doubleBookingConflict() throws Exception {
        bookOk(patient, doctor, date, "10:00:00");
        MvcResult second = book(otherPatient, doctor, date, "10:00:00");
        assertThat(status(second)).isEqualTo(409);
    }

    @Test
    @DisplayName("Réservations simultanées de la même heure : une seule réussit (index unique partiel)")
    void concurrentBookingsOnlyOneSucceeds() throws Exception {
        List<Account> patients = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            patients.add(registerPatient("concurrent." + i + "@test.local"));
        }
        LocalDateTime slotTime = date.atTime(11, 0);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(patients.size());
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (Account account : patients) {
                Callable<Boolean> task = () -> {
                    start.await();
                    try {
                        appointmentService.create(new CreateAppointmentRequest(doctor.doctorId(), slotTime, null),
                                new AuthenticatedUser(account.userId(), "x", User.Role.PATIENT,
                                        account.patientId(), null));
                        return true;
                    } catch (RuntimeException conflict) {
                        return false;
                    }
                };
                results.add(pool.submit(task));
            }
            start.countDown();
            int successes = 0;
            for (Future<Boolean> result : results) {
                successes += result.get() ? 1 : 0;
            }
            assertThat(successes).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        Integer active = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM appointment WHERE status <> 'CANCELLED' AND date_time = ?", Integer.class,
                slotTime);
        assertThat(active).isEqualTo(1);
    }

    @Test
    @DisplayName("Heure hors grille ou hors créneau => 400")
    void bookingMustMatchTheGrid() throws Exception {
        assertThat(status(book(patient, doctor, date, "09:10:00"))).isEqualTo(400);
        assertThat(status(book(patient, doctor, date, "11:45:00"))).isEqualTo(400); // finirait après 12:00
        assertThat(status(book(patient, doctor, date, "14:00:00"))).isEqualTo(400);
        assertThat(status(book(patient, doctor, date.plusDays(1), "09:00:00"))).isEqualTo(400);
    }

    @Test
    @DisplayName("Rendez-vous dans le passé => 400")
    void bookingInThePastRejected() throws Exception {
        assertThat(status(book(patient, doctor, date.minusWeeks(3), "09:00:00"))).isEqualTo(400);
    }

    @Test
    @DisplayName("Un patient ne peut pas avoir deux rendez-vous à la même heure")
    void patientCannotBeInTwoPlacesAtOnce() throws Exception {
        Account secondDoctor = createDoctor("dr.second@cabinet.test");
        createSlot(secondDoctor, date);
        bookOk(patient, doctor, date, "09:00:00");
        assertThat(status(book(patient, secondDoctor, date, "09:00:00"))).isEqualTo(409);
    }

    @Test
    @DisplayName("Annulation : double annulation et annulation d'un rendez-vous passé => 409")
    void cancellationRules() throws Exception {
        long id = bookOk(patient, doctor, date, "09:00:00");
        assertThat(status(perform(jsonPost("/api/appointments/" + id + "/cancel", Map.of()), patient.token())))
                .isEqualTo(200);
        assertThat(status(perform(jsonPost("/api/appointments/" + id + "/cancel", Map.of()), patient.token())))
                .isEqualTo(409);

        long past = insertPastAppointment();
        assertThat(status(perform(jsonPost("/api/appointments/" + past + "/cancel", Map.of()), patient.token())))
                .isEqualTo(409);
        assertThat(status(perform(post("/api/appointments/" + past + "/confirm"), doctor.token()))).isEqualTo(409);
    }

    @Test
    @DisplayName("Confirmation : seulement un rendez-vous en attente")
    void confirmationRules() throws Exception {
        long id = bookOk(patient, doctor, date, "09:00:00");
        MvcResult confirmed = perform(post("/api/appointments/" + id + "/confirm"), doctor.token());
        assertThat(status(confirmed)).isEqualTo(200);
        assertThat(json(confirmed).get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(status(perform(post("/api/appointments/" + id + "/confirm"), doctor.token()))).isEqualTo(409);
    }

    @Test
    @DisplayName("Créneau avec des rendez-vous à venir : suppression et modification refusées (409)")
    void slotWithUpcomingAppointmentsIsProtected() throws Exception {
        long slotId = json(getAs("/api/timeslots/doctor/" + doctor.doctorId(), doctor)).get(0).get("id").asLong();
        long id = bookOk(patient, doctor, date, "11:00:00");

        assertThat(status(perform(delete("/api/timeslots/" + slotId), doctor.token()))).isEqualTo(409);
        String shorter = objectMapper.writeValueAsString(Map.of(
                "dayOfWeek", date.getDayOfWeek().name(), "startTime", "09:00", "endTime", "10:00"));
        assertThat(status(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/timeslots/" + slotId).contentType("application/json").content(shorter), doctor.token())))
                .isEqualTo(409);

        perform(jsonPost("/api/appointments/" + id + "/cancel", Map.of()), patient.token());
        assertThat(status(perform(delete("/api/timeslots/" + slotId), doctor.token()))).isEqualTo(204);
    }

    @Test
    @DisplayName("Créneaux : chevauchement => 409, plage incohérente => 400")
    void slotValidation() throws Exception {
        String day = date.getDayOfWeek().name();
        assertThat(status(perform(jsonPost("/api/timeslots", Map.of("dayOfWeek", day,
                "startTime", "11:00", "endTime", "13:00")), doctor.token()))).isEqualTo(409);
        assertThat(status(perform(jsonPost("/api/timeslots", Map.of("dayOfWeek", day,
                "startTime", "15:00", "endTime", "14:00")), doctor.token()))).isEqualTo(400);
        assertThat(status(perform(jsonPost("/api/timeslots", Map.of("dayOfWeek", day,
                "startTime", "15:00", "endTime", "15:20")), doctor.token()))).isEqualTo(400);
    }

    @Test
    @DisplayName("Suppression d'un patient : refusée avec des rendez-vous à venir, possible ensuite")
    void patientDeletionIsControlled() throws Exception {
        long id = bookOk(patient, doctor, date, "09:00:00");
        Account admin = admin();
        assertThat(status(perform(delete("/api/users/" + patient.userId()), admin.token()))).isEqualTo(409);

        perform(jsonPost("/api/appointments/" + id + "/cancel", Map.of()), admin.token());
        assertThat(status(perform(delete("/api/users/" + patient.userId()), admin.token()))).isEqualTo(204);
        assertThat(status(getAs("/api/users/" + patient.userId(), admin))).isEqualTo(404);
        // Le jeton de l'utilisateur supprimé n'est plus accepté
        assertThat(status(getAs("/api/appointments/me", patient))).isEqualTo(401);
    }

    @Test
    @DisplayName("L'annulation par l'administrateur est tracée ADMIN")
    void adminCancellation() throws Exception {
        long id = bookOk(patient, doctor, date, "09:00:00");
        JsonNode body = json(perform(jsonPost("/api/appointments/" + id + "/cancel",
                Map.of("cancellationReason", "Fermeture exceptionnelle")), admin().token()));
        assertThat(body.get("cancelledBy").asText()).isEqualTo("ADMIN");
        assertThat(body.get("cancellationReason").asText()).isEqualTo("Fermeture exceptionnelle");
    }

    private List<String> availableTimes(LocalDate day) throws Exception {
        MvcResult result = getAs("/api/timeslots/available?doctorId=" + doctor.doctorId() + "&date=" + day, patient);
        assertThat(status(result)).isEqualTo(200);
        List<String> times = new ArrayList<>();
        json(result).forEach(node -> times.add(node.asText()));
        return times;
    }

    private long insertPastAppointment() {
        LocalDateTime past = date.minusWeeks(3).atTime(9, 0);
        return jdbcTemplate.queryForObject("INSERT INTO appointment (patient_id, doctor_id, date_time, status, "
                + "created_at, updated_at) VALUES (?, ?, ?, 'PENDING', now(), now()) RETURNING id", Long.class,
                patient.patientId(), doctor.doctorId(), past);
    }

    private static int status(MvcResult result) {
        return result.getResponse().getStatus();
    }
}
