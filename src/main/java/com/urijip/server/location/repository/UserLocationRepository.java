package com.urijip.server.location.repository;

import java.util.Optional;

import com.urijip.server.location.entity.UserLocation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserLocationRepository extends JpaRepository<UserLocation, Long> {

	// 위치 행이 없으면 공유가 켜진 빈 행을 만든다. 이미 있으면(동시에 다른 요청이 만들었어도) 넣지 않는다.
	// 회원이 없으면 FK 오류도 무시되어 0이다.
	@Modifying
	@Query(value = "insert ignore into user_locations (user_id, sharing_enabled) values (:userId, true)",
			nativeQuery = true)
	int insertIfAbsent(@Param("userId") Long userId);

	// 행을 잠가(SELECT ... FOR UPDATE) 같은 회원의 위치 변경을 한 번에 하나씩 처리한다. 잠근 뒤에는 커밋된 최신 값을 읽는다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select l from UserLocation l where l.userId = :userId")
	Optional<UserLocation> findForUpdateById(@Param("userId") Long userId);

}
