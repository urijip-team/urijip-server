package com.urijip.server.schedule.repository;

import java.util.List;
import java.util.Optional;

import com.urijip.server.schedule.entity.Todo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TodoRepository extends JpaRepository<Todo, Long> {

	// 수정·삭제할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Todo e where e.id = :id")
	Optional<Todo> findForUpdateById(@Param("id") Long id);

	// 마감일이 빠른 순, 마감일이 없는 할 일은 뒤로. done이 null이면 완료 여부와 상관없이 모두.
	@Query("""
			select t from Todo t
			where t.family.id = :familyId and (:done is null or t.done = :done)
			order by case when t.dueDate is null then 1 else 0 end, t.dueDate, t.id
			""")
	List<Todo> findByFamily(@Param("familyId") Long familyId, @Param("done") Boolean done);

	long deleteByFamilyId(Long familyId);

}
