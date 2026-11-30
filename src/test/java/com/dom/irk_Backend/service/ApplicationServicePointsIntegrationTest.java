package com.dom.irk_Backend.service;

import com.dom.irk_Backend.model.*;
import com.dom.irk_Backend.repository.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ApplicationServicePointsIntegrationTest {

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private CandidateRepository candidateRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private RecruitmentRepository recruitmentRepository;

    @Autowired
    private CandidateResultRepository resultRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Test
    @DisplayName("SCRUM-28: Pełny proces integracyjny przeliczania punktów i zapisu aplikacji w bazie")
    void shouldCalculatePointsAndPersistApplicationInDatabase() {
        // 1. Zapisujemy kandydata w bazie
        Candidate candidate = new Candidate();
        candidate.setFirstName("Anna");
        candidate.setLastName("Nowak");
        candidate.setEmail("anna.nowak.test@example.com");
        candidate.setPasswordHash("testHashedPassword123");
        candidate.setPhoneNumber("123456789");
        candidate = candidateRepository.save(candidate);

        // 2. Zapisujemy kierunek wraz z wymaganiami rekrutacyjnymi
        Course course = new Course();
        course.setName("Informatyka Stosowana");
        course.setPlacesLimit(30);

        CourseRequirement mathReq = new CourseRequirement();
        mathReq.setSubjectName("Matematyka");
        mathReq.setMultiplier(1.5);
        mathReq.setCourse(course);

        CourseRequirement itReq = new CourseRequirement();
        itReq.setSubjectName("Informatyka");
        itReq.setMultiplier(2.0);
        itReq.setCourse(course);

        course.setRequirements(List.of(mathReq, itReq));
        course = courseRepository.save(course);

        // 3. Zapisujemy aktywną rekrutację
        Recruitment recruitment = new Recruitment();
        recruitment.setName("Nabór Letni - Informatyka");
        recruitment.setStartDate(LocalDate.now().minusDays(1));
        recruitment.setEndDate(LocalDate.now().plusDays(7));
        recruitment.setIsActive(true);
        recruitment.setCourse(course);
        recruitment = recruitmentRepository.save(recruitment);

        // 4. Zapisujemy wyniki matur kandydata
        // Podstawy: Polski 70 (35 pkt) + Matematyka 90 (45 pkt) + Język angielski 90 (45 pkt) = 125 pkt
        // Rozszerzenia: Matematyka 80 * 1.5 = 120 pkt vs Informatyka 75 * 2.0 = 150 pkt (wygrana)
        // Suma oczekiwana: 125 + 150 = 275 pkt
        CandidateResult r1 = new CandidateResult();
        r1.setCandidate(candidate);
        r1.setSubjectName("Język polski (Podstawa)");
        r1.setScore(70);

        CandidateResult r2 = new CandidateResult();
        r2.setCandidate(candidate);
        r2.setSubjectName("Matematyka (Podstawa)");
        r2.setScore(90);

        CandidateResult r3 = new CandidateResult();
        r3.setCandidate(candidate);
        r3.setSubjectName("Język angielski (Podstawa)");
        r3.setScore(90);

        CandidateResult r4 = new CandidateResult();
        r4.setCandidate(candidate);
        r4.setSubjectName("Matematyka (Rozszerzenie)");
        r4.setScore(80);

        CandidateResult r5 = new CandidateResult();
        r5.setCandidate(candidate);
        r5.setSubjectName("Informatyka (Rozszerzenie)");
        r5.setScore(75);

        resultRepository.saveAll(List.of(r1, r2, r3, r4, r5));

        // 5. Wywołujemy rzeczywistą logikę aplikowania
        Application createdApp = applicationService.applyForRecruitment(candidate.getEmail(), recruitment.getId());

        // 6. Weryfikujemy stan utrwalony w bazie danych
        assertNotNull(createdApp.getId());
        Application persistedApp = applicationRepository.findById(createdApp.getId()).orElseThrow();

        assertEquals(275, persistedApp.getPoints());
        assertEquals("ZŁOŻONA", persistedApp.getStatus());
        assertEquals(candidate.getId(), persistedApp.getCandidate().getId());
        assertEquals(recruitment.getId(), persistedApp.getRecruitment().getId());
    }
}