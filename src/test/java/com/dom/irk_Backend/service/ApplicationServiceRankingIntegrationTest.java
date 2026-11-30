package com.dom.irk_Backend.service;

import com.dom.irk_Backend.model.Application;
import com.dom.irk_Backend.model.Candidate;
import com.dom.irk_Backend.model.CandidateResult;
import com.dom.irk_Backend.model.Course;
import com.dom.irk_Backend.model.CourseRequirement;
import com.dom.irk_Backend.model.Recruitment;
import com.dom.irk_Backend.repository.ApplicationRepository;
import com.dom.irk_Backend.repository.CandidateRepository;
import com.dom.irk_Backend.repository.CandidateResultRepository;
import com.dom.irk_Backend.repository.CourseRepository;
import com.dom.irk_Backend.repository.RecruitmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;


@SpringBootTest
@Transactional
class ApplicationServiceRankingIntegrationTest {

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

    // ---------- pomocnicze ----------

    private Candidate saveCandidate(String email, String lastName) {
        Candidate c = new Candidate();
        c.setFirstName("Jan");
        c.setLastName(lastName);
        c.setEmail(email);
        c.setPasswordHash("testHashedPassword123");
        c.setPhoneNumber("123456789");
        return candidateRepository.save(c);
    }

    private CandidateResult saveResult(Candidate candidate, String subjectName, Integer score) {
        CandidateResult r = new CandidateResult();
        r.setCandidate(candidate);
        r.setSubjectName(subjectName);
        r.setScore(score);
        return resultRepository.save(r);
    }

    private Course saveCourseWithLimit(Integer placesLimit) {
        Course course = new Course();
        course.setName("Informatyka Stosowana");
        course.setPlacesLimit(placesLimit);

        CourseRequirement req = new CourseRequirement();
        req.setSubjectName("Matematyka");
        req.setMultiplier(1.0);
        req.setCourse(course);
        course.setRequirements(List.of(req));

        return courseRepository.save(course);
    }

    private Recruitment saveActiveRecruitment(Course course) {
        Recruitment recruitment = new Recruitment();
        recruitment.setName("NabĂłr Letni - Informatyka");
        recruitment.setStartDate(LocalDate.now().minusDays(1));
        recruitment.setEndDate(LocalDate.now().plusDays(7));
        recruitment.setIsActive(true);
        recruitment.setCourse(course);
        return recruitmentRepository.save(recruitment);
    }

    private void apply(Candidate candidate, Recruitment recruitment) {
        applicationService.applyForRecruitment(candidate.getEmail(), recruitment.getId());
    }
    @Test
    @DisplayName("SCRUM-29/SCRUM-17: Pelny przeplyw - 5 kandydatow, limit 2 -> 2 zakwalifikowanych, 1 rezerwowy, 2 odrzuconych, rekrutacja zamknieta i zapisana w bazie")
    void shouldCloseRecruitmentAndPersistRanking() {
        // 1. Kierunek z limitem 2 miejsc
        Course course = saveCourseWithLimit(2);

        // 2. Aktywna rekrutacja
        Recruitment recruitment = saveActiveRecruitment(course);

        // 3. PiÄ™ciu kandydatow z roznymi wynikami -> rozna liczba punktow (100,90,80,70,60 -> 50,45,40,35,30 pkt)
        int[] scores = {100, 90, 80, 70, 60};
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            Candidate candidate = saveCandidate("kandydat" + (i + 1) + "integration@example.com", "K" + (i + 1));
            saveResult(candidate, "Matematyka (Podstawa)", scores[i]);
            candidates.add(candidate);
            apply(candidate, recruitment);
        }

        // 4. Zakonczenie rekrutacji i przeliczenie rankingu
        applicationService.processRecruitmentResults(recruitment.getId());

        // 5. Weryfikacja statusow utrwalonych w bazie (posortowane malejaco po punktach)
        List<Application> apps = applicationRepository.findByRecruitmentId(recruitment.getId());
        assertEquals(5, apps.size());
        apps.sort((a1, a2) -> Integer.compare(
                a2.getPoints() != null ? a2.getPoints() : 0,
                a1.getPoints() != null ? a1.getPoints() : 0));

        assertEquals("ZAKWALIFIKOWANY", apps.get(0).getStatus()); // 50 pkt
        assertEquals("ZAKWALIFIKOWANY", apps.get(1).getStatus()); // 45 pkt
        assertEquals("LISTA REZERWOWA", apps.get(2).getStatus()); // 40 pkt
        assertEquals("ODRZUCONY", apps.get(3).getStatus());       // 35 pkt
        assertEquals("ODRZUCONY", apps.get(4).getStatus());       // 30 pkt

        // 6. Rekrutacja zostala zamknieta (dezaktywacja)
        Recruitment closed = recruitmentRepository.findById(recruitment.getId()).orElseThrow();
        assertFalse(closed.getIsActive());
    }

    @Test
    @DisplayName("SCRUM-29/SCRUM-17: Pelny przeplyw - mniej kandydatow niz limit (3/5) -> wszyscy zakwalifikowani, rekrutacja zamknieta")
    void shouldQualifyAllAndCloseWhenFewerCandidatesThanLimit() {
        // 1. Kierunek z limitem 5 miejsc (rezerwa ceil(5*0.5)=3)
        Course course = saveCourseWithLimit(5);

        // 2. Aktywna rekrutacja
        Recruitment recruitment = saveActiveRecruitment(course);

        // 3. Trzej kandydaci aplikuja
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Candidate candidate = saveCandidate("mniej" + (i + 1) + "integration@example.com", "M" + (i + 1));
            saveResult(candidate, "Matematyka (Podstawa)", 90 - i * 10);
            candidates.add(candidate);
            apply(candidate, recruitment);
        }

        // 4. Zakonczenie rekrutacji i przeliczenie rankingu
        applicationService.processRecruitmentResults(recruitment.getId());

        // 5. Wszyscy trzej kandydaci zakwalifikowani (limit 5 nie zostaje wyczerpany)
        List<Application> apps = applicationRepository.findByRecruitmentId(recruitment.getId());
        assertEquals(3, apps.size());
        assertTrue(apps.stream().allMatch(a -> "ZAKWALIFIKOWANY".equals(a.getStatus())));

        // 6. Rekrutacja zostala zamknieta
        Recruitment closed = recruitmentRepository.findById(recruitment.getId()).orElseThrow();
        assertFalse(closed.getIsActive());
    }
}

