package com.urijip.server.member.service;

import java.time.LocalDateTime;

import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.global.security.JwtProperties;
import com.urijip.server.global.security.JwtProvider;
import com.urijip.server.location.service.LocationService;
import com.urijip.server.member.dto.request.LoginRequest;
import com.urijip.server.member.dto.request.LogoutRequest;
import com.urijip.server.member.dto.request.ReissueRequest;
import com.urijip.server.member.dto.request.SignupRequest;
import com.urijip.server.member.dto.response.AdminLoginResponse;
import com.urijip.server.member.dto.response.LoginResponse;
import com.urijip.server.member.dto.response.ReissueResponse;
import com.urijip.server.member.dto.response.SignupResponse;
import com.urijip.server.member.entity.RefreshToken;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.entity.UserStatus;
import com.urijip.server.member.repository.DeviceTokenRepository;
import com.urijip.server.member.repository.PaymentInfoRepository;
import com.urijip.server.member.repository.RefreshTokenRepository;
import com.urijip.server.member.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

	private final UserRepository userRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final UserStatusService userStatusService;
	private final LoginAttemptLimiter loginAttemptLimiter;
	private final DeviceTokenRepository deviceTokenRepository;
	private final PaymentInfoRepository paymentInfoRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtProvider jwtProvider;
	private final JwtProperties jwtProperties;
	private final FamilyService familyService;
	private final LocationService locationService;

	@Transactional
	public SignupResponse signup(SignupRequest request) {
		if (userRepository.existsByEmail(request.email())) {
			throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
		}

		User user = User.builder()
				.email(request.email())
				.password(passwordEncoder.encode(request.password()))
				.name(request.name())
				.build();

		// 같은 이메일로 동시에 가입하면 둘 다 위 검사를 통과하므로, email 유니크 제약에 걸린 쪽도 같은 에러로 응답한다.
		try {
			return SignupResponse.from(userRepository.saveAndFlush(user));
		} catch (DataIntegrityViolationException e) {
			throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
		}
	}

	@Transactional
	public LoginResponse login(LoginRequest request) {
		User user = findByCredentials(request);
		validateStatus(user, ErrorCode.LOGIN_FAILED);

		String accessToken = jwtProvider.createAccessToken(user.getId(), user.getRole().name());
		String refreshToken = issueRefreshToken(user);

		return LoginResponse.of(accessToken, refreshToken, user, familyService.hasFamily(user.getId()));
	}

	@Transactional
	public AdminLoginResponse adminLogin(LoginRequest request) {
		User admin = findByCredentials(request);
		if (admin.getRole() != Role.ADMIN) {
			throw new BusinessException(ErrorCode.LOGIN_FAILED);
		}
		validateStatus(admin, ErrorCode.LOGIN_FAILED);

		String accessToken = jwtProvider.createAccessToken(admin.getId(), admin.getRole().name());
		String refreshToken = issueRefreshToken(admin);

		return AdminLoginResponse.of(accessToken, refreshToken, admin);
	}

	@Transactional
	public ReissueResponse reissue(ReissueRequest request) {
		Long userId = jwtProvider.parseRefreshToken(request.refreshToken());
		// 같은 회원의 재발급은 회원 행을 잠가 한 번에 하나씩 처리한다. 토큰을 지우고 새 토큰을 넣는 사이 다른 요청이
		// 같은 토큰을 지우려 기다리면 InnoDB가 교착으로 보고 한쪽을 실패(500)시키기 때문이다.
		User user = userRepository.findForUpdateById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));

		// 한 번 쓴 토큰은 버린다. 같은 토큰으로 동시에 오면 뒤의 요청은 지울 행이 없어 거절된다.
		if (refreshTokenRepository.deleteByToken(request.refreshToken()) == 0) {
			throw new BusinessException(ErrorCode.INVALID_TOKEN);
		}
		validateStatus(user, ErrorCode.INVALID_TOKEN);
		String accessToken = jwtProvider.createAccessToken(user.getId(), user.getRole().name());
		String refreshToken = issueRefreshToken(user);

		return new ReissueResponse(accessToken, refreshToken);
	}

	@Transactional
	public void logout(Long userId, LogoutRequest request) {
		refreshTokenRepository.deleteByTokenAndUserId(request.refreshToken(), userId);
		if (request.fcmToken() != null) {
			deviceTokenRepository.deleteByFcmTokenAndUserId(request.fcmToken(), userId);
		}
	}

	@Transactional
	public void withdraw(Long userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		familyService.leaveFamily(userId);
		refreshTokenRepository.deleteByUserId(userId);
		deviceTokenRepository.deleteByUserId(userId);
		paymentInfoRepository.deleteById(userId);
		locationService.deleteLocation(userId);
		user.withdraw();
		userStatusService.evict(userId);
	}

	// 이메일이 없거나 비밀번호가 틀리면 실패로 센다. 많이 틀려 막힌 동안은 맞는 비밀번호도 거절한다.
	private User findByCredentials(LoginRequest request) {
		loginAttemptLimiter.checkAllowed(request.email());
		User user = userRepository.findByEmail(request.email())
				.filter(found -> passwordEncoder.matches(request.password(), found.getPassword()))
				.orElseThrow(() -> {
					loginAttemptLimiter.recordFailure(request.email());
					return new BusinessException(ErrorCode.LOGIN_FAILED);
				});
		loginAttemptLimiter.reset(request.email());
		return user;
	}

	private String issueRefreshToken(User user) {
		String refreshToken = jwtProvider.createRefreshToken(user.getId());
		refreshTokenRepository.save(new RefreshToken(user, refreshToken,
				LocalDateTime.now().plus(jwtProperties.refreshExpiration())));
		return refreshToken;
	}

	private void validateStatus(User user, ErrorCode withdrawnError) {
		if (user.getStatus() == UserStatus.WITHDRAWN) {
			throw new BusinessException(withdrawnError);
		}
		if (user.getStatus() == UserStatus.SUSPENDED) {
			throw new BusinessException(ErrorCode.USER_SUSPENDED);
		}
	}

}
