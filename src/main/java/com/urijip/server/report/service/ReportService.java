package com.urijip.server.report.service;

import java.util.List;

import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.service.UserService;
import com.urijip.server.photo.service.PhotoService;
import com.urijip.server.report.dto.request.ReportCreateRequest;
import com.urijip.server.report.dto.response.ReportHistoryResponse;
import com.urijip.server.report.dto.response.ReportResponse;
import com.urijip.server.report.entity.Report;
import com.urijip.server.report.entity.ReportStatus;
import com.urijip.server.report.repository.ReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReportService {

	private static final int RECENT_HISTORY_SIZE = 10;

	private final ReportRepository reportRepository;
	private final UserService userService;
	private final PhotoService photoService;

	@Transactional
	public ReportResponse create(Long reporterId, ReportCreateRequest request) {
		User reporter = userService.getUser(reporterId);
		checkTarget(reporterId, request);
		// 처리를 기다리는 신고가 있으면 다시 받지 않는다. 처리나 반려가 끝난 뒤에는 다시 신고할 수 있다.
		if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(reporterId, request.targetType(),
				request.targetId(), ReportStatus.PENDING)) {
			throw new BusinessException(ErrorCode.ALREADY_REPORTED);
		}

		// 신고 버튼을 두 번 눌러 동시에 오면 둘 다 위 검사를 통과하므로, 유니크 인덱스(V3)에 걸린 쪽도 같은 에러로 응답한다.
		try {
			Report report = reportRepository.saveAndFlush(
					new Report(reporter, request.targetType(), request.targetId(), request.reason()));
			return ReportResponse.from(report);
		} catch (DataIntegrityViolationException e) {
			throw new BusinessException(ErrorCode.ALREADY_REPORTED);
		}
	}

	// 사진은 가족 멤버만 볼 수 있으므로, 볼 수 있는 사진만 신고할 수 있다.
	private void checkTarget(Long reporterId, ReportCreateRequest request) {
		switch (request.targetType()) {
			case USER -> {
				if (request.targetId().equals(reporterId)) {
					throw new BusinessException(ErrorCode.CANNOT_REPORT_SELF);
				}
				userService.getUser(request.targetId());
			}
			case PHOTO -> photoService.getAccessiblePhoto(request.targetId(), reporterId);
		}
	}

	// 관리자 회원 상세에 보여 줄 신고 이력. 회원 자신과 그 회원이 올린 사진(지우지 않은 것)에 대한 신고다.
	@Transactional(readOnly = true)
	public ReportHistoryResponse getHistoryAgainst(Long userId) {
		List<Long> photoIds = photoService.getPhotoIdsUploadedBy(userId);
		return ReportHistoryResponse.of(reportRepository.countAgainstUser(userId, photoIds),
				reportRepository.findAgainstUser(userId, photoIds, Limit.of(RECENT_HISTORY_SIZE)));
	}

	@Transactional(readOnly = true)
	public long countPending() {
		return reportRepository.countByStatus(ReportStatus.PENDING);
	}

}
