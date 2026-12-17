package com.urijip.server.report.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.urijip.server.adminlog.entity.AdminAction;
import com.urijip.server.adminlog.entity.AdminLogTargetType;
import com.urijip.server.adminlog.service.AdminLogService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.global.response.PageResponse;
import com.urijip.server.member.dto.request.AdminUserStatusRequest;
import com.urijip.server.member.dto.response.AdminUserResponse;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.entity.UserStatus;
import com.urijip.server.member.service.AdminUserService;
import com.urijip.server.member.service.UserService;
import com.urijip.server.photo.dto.response.PhotoResponse;
import com.urijip.server.photo.service.PhotoService;
import com.urijip.server.report.dto.request.AdminReportHandleRequest;
import com.urijip.server.report.dto.request.AdminReportSearchRequest;
import com.urijip.server.report.dto.response.AdminReportResponse;
import com.urijip.server.report.entity.Report;
import com.urijip.server.report.entity.ReportStatus;
import com.urijip.server.report.entity.ReportTargetType;
import com.urijip.server.report.repository.ReportRepository;
import com.urijip.server.report.repository.ReportTarget;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminReportService {

	private final ReportRepository reportRepository;
	private final UserService userService;
	private final AdminUserService adminUserService;
	private final PhotoService photoService;
	private final AdminLogService adminLogService;

	// 신고 대상은 종류별로 한 번에 읽어 페이지 크기만큼 쿼리가 늘지 않게 한다.
	@Transactional(readOnly = true)
	public PageResponse<AdminReportResponse> search(AdminReportSearchRequest request) {
		PageRequest pageable = PageRequest.of(request.pageOrDefault(), request.sizeOrDefault(),
				Sort.by(Sort.Direction.DESC, "id"));
		Page<Report> reports = reportRepository.search(request.status(), pageable);

		Map<Long, AdminUserResponse> users = userService.getUsers(targetIds(reports, ReportTargetType.USER)).stream()
				.map(AdminUserResponse::from)
				.collect(Collectors.toMap(AdminUserResponse::id, Function.identity()));
		Map<Long, PhotoResponse> photos = photoService.getPhotos(targetIds(reports, ReportTargetType.PHOTO)).stream()
				.collect(Collectors.toMap(PhotoResponse::id, Function.identity()));

		return PageResponse.from(reports.map(report -> switch (report.getTargetType()) {
			case USER -> AdminReportResponse.of(report, users.get(report.getTargetId()), null);
			case PHOTO -> AdminReportResponse.of(report, null, photos.get(report.getTargetId()));
		}));
	}

	// 처리를 기다리는 신고만 처리할 수 있다. 회원 정지는 회원 관리의 정지와 같아서 관리자 계정이나 탈퇴한 회원은 정지할 수 없다.
	// 처리 버튼을 두 번 눌러도 한 번만 처리되도록 신고를 잠가 읽는다. 뒤의 요청은 REPORT_ALREADY_HANDLED.
	@Transactional
	public AdminReportResponse handle(Long reportId, Long adminId, AdminReportHandleRequest request) {
		List<Report> sameTarget = lockSameTarget(reportId);
		Report report = sameTarget.stream()
				.filter(found -> found.getId().equals(reportId))
				.findFirst()
				.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
		if (!report.isPending()) {
			throw new BusinessException(ErrorCode.REPORT_ALREADY_HANDLED);
		}

		switch (request.action()) {
			// 올린 사람이 먼저 지워 사진이 없어도 신고의 목적은 이뤄졌으므로 처리 완료로 둔다.
			case DELETE_PHOTO -> {
				if (report.getTargetType() != ReportTargetType.PHOTO) {
					throw new BusinessException(ErrorCode.REPORT_ACTION_NOT_ALLOWED);
				}
				photoService.deleteByAdmin(report.getTargetId());
				completeAll(sameTarget, userService.getUser(adminId));
			}
			case SUSPEND_USER -> {
				if (report.getTargetType() != ReportTargetType.USER) {
					throw new BusinessException(ErrorCode.REPORT_ACTION_NOT_ALLOWED);
				}
				adminUserService.changeStatus(report.getTargetId(), adminId,
						new AdminUserStatusRequest(UserStatus.SUSPENDED));
				completeAll(sameTarget, userService.getUser(adminId));
			}
			case REJECT -> report.handle(userService.getUser(adminId), ReportStatus.REJECTED);
		}
		// 회원 정지는 회원 상태 변경 기록도 따로 남는다(AdminUserService).
		adminLogService.record(adminId, AdminAction.HANDLE_REPORT, AdminLogTargetType.REPORT, reportId,
				request.action().name());

		return toResponse(report);
	}

	// 사진을 지우거나 회원을 정지하면 같은 대상의 다른 대기 신고도 해결되므로 함께 처리 완료로 둔다.
	// 반려는 신고마다 사유가 달라 그 신고 하나만 반려한다.
	private void completeAll(List<Report> sameTarget, User admin) {
		sameTarget.stream().filter(Report::isPending).forEach(report -> report.handle(admin, ReportStatus.DONE));
	}

	// 사진 삭제·회원 정지는 같은 대상의 다른 신고도 바꾸므로, 처리할 신고 하나만 잠그면 두 관리자가 같은 대상의
	// 다른 신고를 동시에 처리할 때 서로의 신고를 기다리다 교착이 난다. 그래서 같은 대상의 신고를 늘 id 순서로 함께 잠근다.
	// 신고 엔티티를 먼저 읽어 두면 잠가 읽어도 영속성 컨텍스트의 옛 상태가 돌아오므로 대상만 읽는다.
	private List<Report> lockSameTarget(Long reportId) {
		ReportTarget target = reportRepository.findTargetById(reportId)
				.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
		return reportRepository.findForUpdateByTarget(target.getTargetType(), target.getTargetId());
	}

	private AdminReportResponse toResponse(Report report) {
		return switch (report.getTargetType()) {
			case USER -> AdminReportResponse.of(report, userService.getUsers(List.of(report.getTargetId())).stream()
					.findFirst().map(AdminUserResponse::from).orElse(null), null);
			case PHOTO -> AdminReportResponse.of(report, null,
					photoService.getPhotos(List.of(report.getTargetId())).stream().findFirst().orElse(null));
		};
	}

	private List<Long> targetIds(Page<Report> reports, ReportTargetType targetType) {
		return reports.stream()
				.filter(report -> report.getTargetType() == targetType)
				.map(Report::getTargetId)
				.distinct()
				.toList();
	}

}
