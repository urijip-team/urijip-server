package com.urijip.server.sos.repository;

import java.util.Optional;

import com.urijip.server.sos.entity.SosAlert;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SosAlertRepository extends JpaRepository<SosAlert, Long> {

	// 처리할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from SosAlert e where e.id = :id")
	Optional<SosAlert> findForUpdateById(@Param("id") Long id);

	// 진행 중인 SOS를 먼저 보여 주고, 그 안에서는 최신순이다.
	@EntityGraph(attributePaths = {"user", "resolvedBy"})
	@Query("""
			select a from SosAlert a
			where a.family.id = :familyId
			order by case when a.resolvedAt is null then 0 else 1 end, a.id desc
			""")
	Page<SosAlert> findHistory(@Param("familyId") Long familyId, Pageable pageable);

	@Modifying
	@Query("delete from SosAlert a where a.family.id = :familyId")
	int deleteByFamilyId(@Param("familyId") Long familyId);

}
