package com.urijip.server.notice.repository;

import java.util.Optional;

import com.urijip.server.notice.entity.Notice;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

	// 수정·삭제할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Notice e where e.id = :id")
	Optional<Notice> findForUpdateById(@Param("id") Long id);

	// 관리자 목록은 작성자 이름을 함께 보여 주므로 작성자를 한 번에 읽는다.
	@EntityGraph(attributePaths = "createdBy")
	@Query("select n from Notice n")
	Page<Notice> findAllWithCreatedBy(Pageable pageable);

}
