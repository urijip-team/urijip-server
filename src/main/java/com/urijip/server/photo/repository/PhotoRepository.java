package com.urijip.server.photo.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.urijip.server.photo.entity.Photo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PhotoRepository extends JpaRepository<Photo, Long> {

	@EntityGraph(attributePaths = "uploader")
	Page<Photo> findByAlbumId(Long albumId, Pageable pageable);

	@EntityGraph(attributePaths = {"album", "album.family"})
	Optional<Photo> findWithAlbumById(Long photoId);

	@EntityGraph(attributePaths = "uploader")
	List<Photo> findByIdIn(Collection<Long> photoIds);

	Optional<Photo> findFirstByAlbumIdAndIdNotOrderByIdDesc(Long albumId, Long excludedPhotoId);

	// 여러 앨범의 사진 수를 쿼리 한 번으로 센다. 사진이 없는 앨범은 결과에 없다.
	@Query("""
			select p.album.id as albumId, count(p) as photoCount
			from Photo p
			where p.album.id in :albumIds
			group by p.album.id
			""")
	List<AlbumPhotoCount> countByAlbumIds(@Param("albumIds") Collection<Long> albumIds);

	List<Photo> findByAlbumFamilyId(Long familyId);

	// 가족을 지울 때 S3 파일도 지우려고 key만 읽는다.
	@Query("select p.imageKey as imageKey, p.thumbnailKey as thumbnailKey from Photo p where p.album.family.id = :familyId")
	List<PhotoFileKeys> findFileKeysByFamilyId(@Param("familyId") Long familyId);

	// 가족의 사진을 쿼리 한 번으로 지운다. 댓글을 먼저 지우고 앨범의 대표 사진을 비운 뒤에 부른다.
	@Modifying
	@Query("delete from Photo p where p.album.id in (select a.id from Album a where a.family.id = :familyId)")
	int deleteByFamilyId(@Param("familyId") Long familyId);

	@Query("select p.id from Photo p where p.uploader.id = :uploaderId")
	List<Long> findIdsByUploaderId(@Param("uploaderId") Long uploaderId);

}
