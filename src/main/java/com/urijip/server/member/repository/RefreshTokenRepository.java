package com.urijip.server.member.repository;

import java.util.Optional;

import com.urijip.server.member.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	Optional<RefreshToken> findByToken(String token);

	// 지운 행 수를 돌려준다. 같은 토큰으로 동시에 재발급하면 먼저 지운 쪽만 1을 받는다.
	@Modifying
	@Query("delete from RefreshToken r where r.token = :token")
	int deleteByToken(@Param("token") String token);

	long deleteByTokenAndUserId(String token, Long userId);

	long deleteByUserId(Long userId);

}
