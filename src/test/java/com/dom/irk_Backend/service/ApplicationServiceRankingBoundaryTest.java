package com.dom.irk_Backend.service;

import com.dom.irk_Backend.model.Application;
import com.dom.irk_Backend.model.Course;
import com.dom.irk_Backend.model.Recruitment;
import com.dom.irk_Backend.repository.ApplicationRepository;
import com.dom.irk_Backend.repository.CandidateRepository;
import com.dom.irk_Backend.repository.RecruitmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicationServiceRankingBoundaryTest {

    private static final String STATUS_QUALIFIED = "ZAKWALIFIKOWANY";
    private static final String STATUS_RESERVE = "LISTA REZERWOWA";
    private static final String STATUS_REJECTED = "ODRZUCONY";
    private static final String STATUS_SUBMITTED = "ZLOZONA";

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private RecruitmentRepository recruitmentRepository;

    @InjectMocks
    private ApplicationService applicationService;

    private Course course(Integer placesLimit) {
        Course c = new Course();
        c.setName("Informatyka");
        c.setPlacesLimit(placesLimit);
        return c;
    }

    private Recruitment openRecruitment(Course course) {
        Recruitment r = new Recruitment();
        r.setId(10);
        r.setIsActive(true);
        r.setStartDate(LocalDate.now().minusDays(1));
        r.setEndDate(LocalDate.now().plusDays(1));
        r.setCourse(course);
        return r;
    }

    private Application applicationWithPoints(Integer points) {
        Application a = new Application();
        a.setPoints(points);
        a.setStatus(STATUS_SUBMITTED);
        return a;
    }

    private void givenRecruitmentAndApplications(Recruitment recruitment, Application... applications) {
        when(recruitmentRepository.findById(10)).thenReturn(Optional.of(recruitment));
        when(applicationRepository.findByRecruitmentId(10))
                .thenReturn(new ArrayList<>(List.of(applications)));
    }

    @Test
    @DisplayName("Boundary: no candidates (empty list) -> recruitment closed, no statuses assigned")
    void shouldCloseRecruitmentWhenNoCandidates() {
        Recruitment recruitment = openRecruitment(course(2));
        givenRecruitmentAndApplications(recruitment);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        verify(applicationRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Boundary: candidate count equals limit (3/3) -> all qualified, no reserve or rejected")
    void shouldQualifyAllWhenCandidateCountEqualsLimit() {
        Recruitment recruitment = openRecruitment(course(3));
        Application a90 = applicationWithPoints(90);
        Application a80 = applicationWithPoints(80);
        Application a70 = applicationWithPoints(70);
        givenRecruitmentAndApplications(recruitment, a90, a80, a70);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(a90.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a80.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a70.getStatus()).isEqualTo(STATUS_QUALIFIED);
    }

    @Test
    @DisplayName("Boundary: count equals limit + reserve (2+1=3) -> 2 qualified, 1 reserve, 0 rejected")
    void shouldFillReserveWhenCandidateCountEqualsLimitPlusReserve() {
        Recruitment recruitment = openRecruitment(course(2));
        Application a90 = applicationWithPoints(90);
        Application a80 = applicationWithPoints(80);
        Application a70 = applicationWithPoints(70);
        givenRecruitmentAndApplications(recruitment, a90, a80, a70);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(a90.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a80.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a70.getStatus()).isEqualTo(STATUS_RESERVE);
    }

    @Test
    @DisplayName("Boundary: count exceeds limit + reserve by 1 (2+1+1=4) -> 2 qualified, 1 reserve, 1 rejected")
    void shouldRejectOneWhenCandidateCountExceedsLimitPlusReserveByOne() {
        Recruitment recruitment = openRecruitment(course(2));
        Application a90 = applicationWithPoints(90);
        Application a80 = applicationWithPoints(80);
        Application a70 = applicationWithPoints(70);
        Application a60 = applicationWithPoints(60);
        givenRecruitmentAndApplications(recruitment, a90, a80, a70, a60);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(a90.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a80.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a70.getStatus()).isEqualTo(STATUS_RESERVE);
        assertThat(a60.getStatus()).isEqualTo(STATUS_REJECTED);
    }

    @Test
    @DisplayName("Boundary: fewer candidates than limit (3/5) -> all qualified, reserve/rejection untouched")
    void shouldQualifyAllWhenFewerCandidatesThanLimit() {
        Recruitment recruitment = openRecruitment(course(5));
        Application a100 = applicationWithPoints(100);
        Application a90 = applicationWithPoints(90);
        Application a80 = applicationWithPoints(80);
        givenRecruitmentAndApplications(recruitment, a100, a90, a80);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(a100.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a90.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a80.getStatus()).isEqualTo(STATUS_QUALIFIED);
    }

    @Test
    @DisplayName("Boundary: many candidates at small limit (10/1+1) -> 1 qualified, 1 reserve, 8 rejected")
    void shouldRejectMajorityWhenManyCandidates() {
        Recruitment recruitment = openRecruitment(course(1));
        Application[] apps = new Application[10];
        for (int i = 0; i < 10; i++) {
            apps[i] = applicationWithPoints(100 - i * 10);
        }
        givenRecruitmentAndApplications(recruitment, apps);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(apps[0].getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(apps[1].getStatus()).isEqualTo(STATUS_RESERVE);
        for (int i = 2; i < 10; i++) {
            assertThat(apps[i].getStatus()).isEqualTo(STATUS_REJECTED);
        }
    }

    @Test
    @DisplayName("Boundary: unsorted list -> order determined only by points (descending)")
    void shouldSortByPointsDescendingRegardlessOfInputOrder() {
        Recruitment recruitment = openRecruitment(course(2));
        Application a30 = applicationWithPoints(30);
        Application a90 = applicationWithPoints(90);
        Application a10 = applicationWithPoints(10);
        Application a70 = applicationWithPoints(70);
        givenRecruitmentAndApplications(recruitment, a30, a90, a10, a70);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(a90.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a70.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(a30.getStatus()).isEqualTo(STATUS_RESERVE);
        assertThat(a10.getStatus()).isEqualTo(STATUS_REJECTED);
    }

    @Test
    @DisplayName("Boundary: null points treated as 0 and placed at end")
    void shouldTreatNullPointsAsZeroAndPlaceAtEnd() {
        Recruitment recruitment = openRecruitment(course(1));
        Application withPoints = applicationWithPoints(50);
        Application nullPoints = applicationWithPoints(null);
        givenRecruitmentAndApplications(recruitment, withPoints, nullPoints);
        applicationService.processRecruitmentResults(10);
        assertThat(recruitment.getIsActive()).isFalse();
        assertThat(withPoints.getStatus()).isEqualTo(STATUS_QUALIFIED);
        assertThat(nullPoints.getStatus()).isEqualTo(STATUS_RESERVE);
    }
}