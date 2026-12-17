package com.urijip.server.report.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.config.JpaAuditingConfig;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.report.entity.Report;
import com.urijip.server.report.entity.ReportStatus;
import com.urijip.server.report.entity.ReportTargetType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class ReportRepositoryTest {

	@Autowired
	private ReportRepository reportRepository;

	@Autowired
	private UserRepository userRepository;

	private User mom;

	@BeforeEach
	void setUp() {
		mom = userRepository.saveAndFlush(User.builder()
				.email("mom@example.com")
				.password("encoded-password")
				.name("김엄마")
				.build());
	}

	@Test
	void findAgainstUserReturnsReportsOnUserAndTheirPhotosNewestFirst() {
		Report onUser = reportRepository.save(new Report(mom, ReportTargetType.USER, 7L, "욕설"));
		Report onPhoto = reportRepository.save(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절한 사진"));
		reportRepository.save(new Report(mom, ReportTargetType.PHOTO, 7L, "다른 사람 사진"));
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 8L, "다른 회원"));

		assertThat(reportRepository.findAgainstUser(7L, List.of(42L, 43L), Limit.of(10)))
				.extracting(Report::getId).containsExactly(onPhoto.getId(), onUser.getId());
		assertThat(reportRepository.findAgainstUser(7L, List.of(42L, 43L), Limit.of(1)))
				.extracting(Report::getId).containsExactly(onPhoto.getId());
		assertThat(reportRepository.countAgainstUser(7L, List.of(42L, 43L))).isEqualTo(2);
	}

	@Test
	void findAgainstUserWorksWithoutPhotos() {
		Report onUser = reportRepository.save(new Report(mom, ReportTargetType.USER, 7L, "욕설"));
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절한 사진"));

		assertThat(reportRepository.findAgainstUser(7L, List.of(), Limit.of(10)))
				.extracting(Report::getId).containsExactly(onUser.getId());
		assertThat(reportRepository.countAgainstUser(7L, List.of())).isEqualTo(1);
	}

	@Test
	void secondPendingReportOnSameTargetIsRejectedByUniqueIndex() {
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 7L, "욕설"));

		assertThatThrownBy(() -> reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 7L, "또 욕설")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void handledReportDoesNotBlockNewReportOnSameTarget() {
		Report handled = reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 7L, "욕설"));
		handled.handle(mom, ReportStatus.REJECTED);
		reportRepository.saveAndFlush(handled);

		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 7L, "또 욕설"));
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 7L, "대상 종류가 다름"));

		assertThat(reportRepository.count()).isEqualTo(3);
	}

	@Test
	void newReportIsPendingWithoutHandler() {
		Report report = reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절한 사진"));

		Report found = reportRepository.findById(report.getId()).orElseThrow();
		assertThat(found.getReporter().getId()).isEqualTo(mom.getId());
		assertThat(found.getTargetType()).isEqualTo(ReportTargetType.PHOTO);
		assertThat(found.getTargetId()).isEqualTo(42L);
		assertThat(found.getReason()).isEqualTo("부적절한 사진");
		assertThat(found.getStatus()).isEqualTo(ReportStatus.PENDING);
		assertThat(found.getHandledBy()).isNull();
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void existsByReporterAndTargetMatchesOnlySameReporterTargetAndStatus() {
		User dad = userRepository.saveAndFlush(User.builder()
				.email("dad@example.com")
				.password("encoded-password")
				.name("김아빠")
				.build());
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절한 사진"));

		assertThat(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(mom.getId(),
				ReportTargetType.PHOTO, 42L, ReportStatus.PENDING)).isTrue();
		assertThat(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(dad.getId(),
				ReportTargetType.PHOTO, 42L, ReportStatus.PENDING)).isFalse();
		assertThat(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(mom.getId(),
				ReportTargetType.USER, 42L, ReportStatus.PENDING)).isFalse();
		assertThat(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(mom.getId(),
				ReportTargetType.PHOTO, 43L, ReportStatus.PENDING)).isFalse();
		assertThat(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(mom.getId(),
				ReportTargetType.PHOTO, 42L, ReportStatus.DONE)).isFalse();
	}

	@Test
	void findForUpdateByTargetReturnsAllReportsOfThatTargetInIdOrder() {
		User dad = userRepository.saveAndFlush(User.builder()
				.email("dad@example.com")
				.password("encoded-password")
				.name("김아빠")
				.build());
		Report fromMom = reportRepository.save(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절"));
		Report fromDad = reportRepository.save(new Report(dad, ReportTargetType.PHOTO, 42L, "불쾌함"));
		fromMom.handle(dad, ReportStatus.REJECTED);
		reportRepository.save(new Report(mom, ReportTargetType.USER, 42L, "욕설"));
		reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 43L, "다른 사진"));

		// 처리된 신고도 함께 잠근다.
		assertThat(reportRepository.findForUpdateByTarget(ReportTargetType.PHOTO, 42L))
				.extracting(Report::getId)
				.containsExactly(fromMom.getId(), fromDad.getId());
	}

	@Test
	void findTargetByIdReturnsTargetTypeAndId() {
		Report saved = reportRepository.saveAndFlush(new Report(mom, ReportTargetType.PHOTO, 42L, "부적절"));

		assertThat(reportRepository.findTargetById(saved.getId())).get()
				.satisfies(target -> {
					assertThat(target.getTargetType()).isEqualTo(ReportTargetType.PHOTO);
					assertThat(target.getTargetId()).isEqualTo(42L);
				});
		assertThat(reportRepository.findTargetById(999_999L)).isEmpty();
	}

	@Test
	void searchFiltersByStatusNewestFirst() {
		Report first = reportRepository.save(new Report(mom, ReportTargetType.PHOTO, 1L, "첫 신고"));
		Report done = reportRepository.save(new Report(mom, ReportTargetType.PHOTO, 2L, "처리된 신고"));
		ReflectionTestUtils.setField(done, "status", ReportStatus.DONE);
		Report last = reportRepository.saveAndFlush(new Report(mom, ReportTargetType.USER, 3L, "마지막 신고"));
		PageRequest pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));

		assertThat(reportRepository.search(ReportStatus.PENDING, pageable).getContent())
				.extracting(Report::getId)
				.containsExactly(last.getId(), first.getId());
		assertThat(reportRepository.search(ReportStatus.DONE, pageable).getContent())
				.extracting(Report::getId)
				.containsExactly(done.getId());
		Page<Report> all = reportRepository.search(null, pageable);
		assertThat(all.getContent()).extracting(Report::getId)
				.containsExactly(last.getId(), done.getId(), first.getId());
		assertThat(all.getTotalElements()).isEqualTo(3);
	}

}
