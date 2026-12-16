package com.urijip.server.allowance.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.urijip.server.allowance.entity.AllowanceRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AllowanceRequestRepository extends JpaRepository<AllowanceRequest, Long> {

	// 처리(보냄·거절)할 때 쓴다. 행을 잠가(SELECT ... FOR UPDATE) 같은 요청을 동시에 처리하지 못하게 하고,
	// 잠근 뒤에는 커밋된 최신 상태를 읽는다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from AllowanceRequest a where a.id = :id")
	Optional<AllowanceRequest> findForUpdateById(@Param("id") Long id);

	// 내가 보낸 요청 중 [from, to)에 만든 것. 최신순이다.
	@EntityGraph(attributePaths = {"family", "requester", "receiver"})
	@Query("""
			select a from AllowanceRequest a
			where a.requester.id = :userId and a.createdAt >= :from and a.createdAt < :to
			order by a.id desc
			""")
	List<AllowanceRequest> findSent(@Param("userId") Long userId, @Param("from") LocalDateTime from,
			@Param("to") LocalDateTime to);

	// 내가 받은 요청 중 [from, to)에 만든 것. 최신순이다.
	@EntityGraph(attributePaths = {"family", "requester", "receiver"})
	@Query("""
			select a from AllowanceRequest a
			where a.receiver.id = :userId and a.createdAt >= :from and a.createdAt < :to
			order by a.id desc
			""")
	List<AllowanceRequest> findReceived(@Param("userId") Long userId, @Param("from") LocalDateTime from,
			@Param("to") LocalDateTime to);

	@Modifying
	@Query("delete from AllowanceRequest a where a.family.id = :familyId")
	int deleteByFamilyId(@Param("familyId") Long familyId);

}
