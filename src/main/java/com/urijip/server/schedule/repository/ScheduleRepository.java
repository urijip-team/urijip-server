package com.urijip.server.schedule.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.urijip.server.schedule.entity.Schedule;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

	// 수정·삭제할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Schedule e where e.id = :id")
	Optional<Schedule> findForUpdateById(@Param("id") Long id);

	// [from, to) 구간과 하루라도 겹치는 일정. 여러 달에 걸친 일정도 포함된다.
	@EntityGraph(attributePaths = "participantIds")
	@Query("""
			select s from Schedule s
			where s.family.id = :familyId and s.startAt < :to and s.endAt >= :from
			order by s.startAt, s.id
			""")
	List<Schedule> findOverlapping(@Param("familyId") Long familyId, @Param("from") LocalDateTime from,
			@Param("to") LocalDateTime to);

	// [from, to)에 시작하는 모든 가족의 일정. 일정 알림에 쓴다.
	@EntityGraph(attributePaths = {"participantIds", "family"})
	@Query("""
			select s from Schedule s
			where s.startAt >= :from and s.startAt < :to
			order by s.startAt, s.id
			""")
	List<Schedule> findStartingBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

	long deleteByFamilyId(Long familyId);

}
