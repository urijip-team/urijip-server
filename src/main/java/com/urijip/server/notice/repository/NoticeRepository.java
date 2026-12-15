package com.urijip.server.notice.repository;

import com.urijip.server.notice.entity.Notice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

	// 관리자 목록은 작성자 이름을 함께 보여 주므로 작성자를 한 번에 읽는다.
	@EntityGraph(attributePaths = "createdBy")
	@Query("select n from Notice n")
	Page<Notice> findAllWithCreatedBy(Pageable pageable);

}
