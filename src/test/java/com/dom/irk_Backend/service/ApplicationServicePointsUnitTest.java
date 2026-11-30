package com.dom.irk_Backend.service;

import com.dom.irk_Backend.model.*;
import com.dom.irk_Backend.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApplicationServicePointsUnitTest {

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private RecruitmentRepository recruitmentRepository;

    @Mock
    private CandidateResultRepository resultRepository;

    @InjectMocks
    private ApplicationService applicationService;

    private Candidate candidate;
    private Recruitment recruitment;
    private Course course;

    @BeforeEach
    void setUp() {
        candidate = new Candidate();
        candidate.setEmail("jan.kowalski@example.com");

        course = new Course();
        course.setRequirements(Collections.emptyList());

        recruitment = new Recruitment();
        recruitment.setId(1);
        recruitment.setIsActive(true);
        recruitment.setStartDate(LocalDate.now().minusDays(2));
        recruitment.setEndDate(LocalDate.now().plusDays(5));
        recruitment.setCourse(course);

        // Wspólne mocki dla poprawnej walidacji wstępnej aplikacji
        lenient().when(candidateRepository.findByEmail(candidate.getEmail())).thenReturn(Optional.of(candidate));
        lenient().when(recruitmentRepository.findById(1)).thenReturn(Optional.of(recruitment));
        lenient().when(applicationRepository.existsByCandidateAndRecruitment(candidate, recruitment)).thenReturn(false);
        lenient().when(applicationRepository.save(any(Application.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("SCRUM-24: Powinien wybrać optymalny przedmiot rozszerzony po uwzględnieniu mnożnika")
    void shouldSelectOptimalExtendedSubjectWithMultiplier() {
        // Wymagania kierunku z różnymi mnożnikami
        CourseRequirement mathReq = new CourseRequirement();
        mathReq.setSubjectName("Matematyka");
        mathReq.setMultiplier(2.0);

        CourseRequirement physicsReq = new CourseRequirement();
        physicsReq.setSubjectName("Fizyka");
        physicsReq.setMultiplier(1.5);

        CourseRequirement itReq = new CourseRequirement();
        itReq.setSubjectName("Informatyka");
        itReq.setMultiplier(1.0);

        course.setRequirements(List.of(mathReq, physicsReq, itReq));

        // Wyniki kandydata:
        // Matematyka: 60 * 2.0 = 120.0 pkt (optymalny wybór mimo niższego wyniku procentowego)
        // Fizyka:     70 * 1.5 = 105.0 pkt
        // Informatyka:90 * 1.0 = 90.0 pkt
        List<CandidateResult> results = List.of(
                createResult("Matematyka (Rozszerzenie)", 60),
                createResult("Fizyka (Rozszerzenie)", 70),
                createResult("Informatyka (Rozszerzenie)", 90)
        );
        when(resultRepository.findByCandidateId(any())).thenReturn(results);

        Application savedApp = applicationService.applyForRecruitment(candidate.getEmail(), 1);

        assertEquals(120, savedApp.getPoints());
        assertEquals("ZŁOŻONA", savedApp.getStatus());
    }

    @Test
    @DisplayName("SCRUM-25: Powinien poprawnie zsumować punkty z matur podstawowych z wagą 0.5")
    void shouldSumBaseSubjectsWithWeight() {
        // 3 przedmioty podstawowe (80*0.5 + 90*0.5 + 100*0.5 = 40 + 45 + 50 = 135 pkt)
        List<CandidateResult> results = List.of(
                createResult("Język polski (Podstawa)", 80),
                createResult("Matematyka (Podstawa)", 90),
                createResult("Język angielski (Podstawa)", 100)
        );
        when(resultRepository.findByCandidateId(any())).thenReturn(results);

        Application savedApp = applicationService.applyForRecruitment(candidate.getEmail(), 1);

        assertEquals(135, savedApp.getPoints());
    }

    @Test
    @DisplayName("SCRUM-26: Powinien rzucić IllegalStateException, gdy kandydat nie ma wprowadzonych wyników")
    void shouldThrowExceptionWhenCandidateHasNoResults() {
        // Pusta lista wyników w bazie
        when(resultRepository.findByCandidateId(any())).thenReturn(Collections.emptyList());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> applicationService.applyForRecruitment(candidate.getEmail(), 1)
        );

        assertEquals("Musisz najpierw uzupełnić swoje wyniki egzaminów maturalnych w profilu!", exception.getMessage());
        verify(applicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("SCRUM-27: Powinien poprawnie zaokrąglać ułamkowe wyniki punktowe za pomocą Math.round()")
    void shouldProperlyRoundFractionalPoints() {
        // Matematyka podstawa: 81 * 0.5 = 40.5 -> Math.round(40.5) = 41
        CourseRequirement mathReq = new CourseRequirement();
        mathReq.setSubjectName("Matematyka");
        mathReq.setMultiplier(1.2);
        course.setRequirements(List.of(mathReq));

        // Przypadek 1: 40.5 + (50 * 1.2 = 60.0) = 100.5 -> zaokrąglenie w górę do 101
        List<CandidateResult> resultsRoundUp = List.of(
                createResult("Matematyka (Podstawa)", 81),
                createResult("Matematyka (Rozszerzenie)", 50)
        );
        when(resultRepository.findByCandidateId(any())).thenReturn(resultsRoundUp);

        Application appRoundUp = applicationService.applyForRecruitment(candidate.getEmail(), 1);
        assertEquals(101, appRoundUp.getPoints());

        // Przypadek 2: 40.0 + (51 * 1.2 = 61.2) = 101.2 -> zaokrąglenie w dół do 101
        List<CandidateResult> resultsRoundDown = List.of(
                createResult("Matematyka (Podstawa)", 80),
                createResult("Matematyka (Rozszerzenie)", 51)
        );
        when(resultRepository.findByCandidateId(any())).thenReturn(resultsRoundDown);

        Application appRoundDown = applicationService.applyForRecruitment(candidate.getEmail(), 1);
        assertEquals(101, appRoundDown.getPoints());
    }

    private CandidateResult createResult(String subjectName, int score) {
        CandidateResult res = new CandidateResult();
        res.setSubjectName(subjectName);
        res.setScore(score);
        return res;
    }
}
