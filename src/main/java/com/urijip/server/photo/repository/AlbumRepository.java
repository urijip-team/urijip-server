package com.urijip.server.photo.repository;

import java.util.List;
import java.util.Optional;

import com.urijip.server.photo.entity.Album;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlbumRepository extends JpaRepository<Album, Long> {

	@EntityGraph(attributePaths = "coverPhoto")
	List<Album> findByFamilyIdOrderByIdDesc(Long familyId);

	// 앨범 행을 잠가(FOR UPDATE) 사진 올리기·지우기를 앨범마다 한 번에 하나씩 처리한다. 대표 사진이 지워진 사진을 가리키지 않게 한다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Album a where a.id = :id")
	Optional<Album> findForUpdateById(@Param("id") Long id);

	// albums와 photos가 서로를 참조하므로, 가족의 사진을 지우기 전에 대표 사진을 쿼리 한 번으로 비운다.
	// 영속성 컨텍스트를 거치지 않으므로 같은 트랜잭션에서 읽어 둔 앨범 엔티티에는 반영되지 않는다.
	@Modifying
	@Query("update Album a set a.coverPhoto = null where a.family.id = :familyId")
	int clearCoverPhotoByFamilyId(@Param("familyId") Long familyId);

	// 가족의 앨범을 쿼리 한 번으로 지운다. 앨범의 사진을 모두 지운 뒤에 부른다.
	@Modifying
	@Query("delete from Album a where a.family.id = :familyId")
	int deleteByFamilyId(@Param("familyId") Long familyId);

}
