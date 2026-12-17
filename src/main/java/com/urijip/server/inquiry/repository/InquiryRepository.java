package com.urijip.server.inquiry.repository;

import java.util.Optional;

import com.urijip.server.inquiry.entity.Inquiry;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InquiryRepository extends JpaRepository<Inquiry, Long> {

	// 처리할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Inquiry e where e.id = :id")
	Optional<Inquiry> findForUpdateById(@Param("id") Long id);

	Page<Inquiry> findByUserId(Long userId, Pageable pageable);

	long countByAnsweredAtIsNull();

	// answered가 null이면 모두 돌려준다. 미답변을 먼저 보여 주고, 그 안에서는 최신순이다.
	@EntityGraph(attributePaths = {"user", "answeredBy"})
	@Query("""
			select i from Inquiry i
			where :answered is null
				or (:answered = true and i.answeredAt is not null)
				or (:answered = false and i.answeredAt is null)
			order by case when i.answeredAt is null then 0 else 1 end, i.id desc
			""")
	Page<Inquiry> search(@Param("answered") Boolean answered, Pageable pageable);

}
