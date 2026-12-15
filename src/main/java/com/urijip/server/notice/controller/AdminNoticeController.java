package com.urijip.server.notice.controller;

import com.urijip.server.global.response.ApiResponse;
import com.urijip.server.global.response.PageResponse;
import com.urijip.server.notice.dto.request.AdminNoticeCreateRequest;
import com.urijip.server.notice.dto.request.AdminNoticeSearchRequest;
import com.urijip.server.notice.dto.request.AdminNoticeUpdateRequest;
import com.urijip.server.notice.dto.response.AdminNoticeResponse;
import com.urijip.server.notice.service.AdminNoticeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/notices")
@RequiredArgsConstructor
public class AdminNoticeController {

	private final AdminNoticeService adminNoticeService;

	@GetMapping
	public ApiResponse<PageResponse<AdminNoticeResponse>> getNotices(
			@ModelAttribute AdminNoticeSearchRequest request) {
		return ApiResponse.success(adminNoticeService.getNotices(request));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminNoticeResponse> create(@AuthenticationPrincipal Long adminId,
			@Valid @RequestBody AdminNoticeCreateRequest request) {
		return ApiResponse.success(adminNoticeService.create(adminId, request));
	}

	@PatchMapping("/{noticeId}")
	public ApiResponse<AdminNoticeResponse> update(@AuthenticationPrincipal Long adminId,
			@PathVariable Long noticeId, @Valid @RequestBody AdminNoticeUpdateRequest request) {
		return ApiResponse.success(adminNoticeService.update(noticeId, adminId, request));
	}

	@DeleteMapping("/{noticeId}")
	public ApiResponse<Void> delete(@AuthenticationPrincipal Long adminId, @PathVariable Long noticeId) {
		adminNoticeService.delete(noticeId, adminId);
		return ApiResponse.success(null);
	}

}
