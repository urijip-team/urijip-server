package com.urijip.server.family.repository;

import java.util.Optional;

import com.urijip.server.family.entity.Family;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FamilyRepository extends JpaRepository<Family, Long> {

	boolean existsByInviteCode(String inviteCode);

	Optional<Family> findByInviteCode(String inviteCode);

	// 가족 행을 잠가(SELECT ... FOR UPDATE) 가입·나가기·장소 추가처럼 가족 단위로 겹치면 안 되는 작업을 한 번에 하나씩 처리한다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select f from Family f where f.id = :id")
	Optional<Family> findForUpdateById(@Param("id") Long id);

}
