package com.urijip.server.photo.repository;

import java.util.List;

import com.urijip.server.photo.entity.Album;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlbumRepository extends JpaRepository<Album, Long> {

	@EntityGraph(attributePaths = "coverPhoto")
	List<Album> findByFamilyIdOrderByIdDesc(Long familyId);

	List<Album> findByFamilyId(Long familyId);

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
