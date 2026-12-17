package com.urijip.server.photo.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.urijip.server.photo.entity.Photo;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

	// 대표 사진을 지울 때 대신할 사진을 고른다. 앨범을 잠근 뒤 부르며, 그 사이 지워진 사진을 고르지 않도록
	// 잠금 읽기(FOR SHARE)로 최신 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Photo> findFirstByAlbumIdAndIdNotOrderByIdDesc(Long albumId, Long excludedPhotoId);

	// 엔티티를 영속성 컨텍스트에 올리지 않고 앨범 id만 읽는다. 앨범을 잠가 읽을 때 미리 읽어 둔 옛 값이 섞이지 않게 한다.
	@Query("select p.album.id from Photo p where p.id = :id")
	Optional<Long> findAlbumIdById(@Param("id") Long id);

	// 앨범을 잠근 뒤 지울 사진을 잠가(FOR UPDATE) 읽는다. 같은 사진을 동시에 지우면 뒤의 요청은 사진이 없다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Photo p where p.id = :id")
	Optional<Photo> findForUpdateById(@Param("id") Long id);

	// 댓글을 다는 동안 사진이 지워지지 않게 잠가(FOR SHARE) 읽는다. 앨범은 함께 잠그지 않는다.
	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select p from Photo p where p.id = :id")
	Optional<Photo> findForShareById(@Param("id") Long id);

	// 여러 앨범의 사진 수를 쿼리 한 번으로 센다. 사진이 없는 앨범은 결과에 없다.
	@Query("""
			select p.album.id as albumId, count(p) as photoCount
			from Photo p
			where p.album.id in :albumIds
			group by p.album.id
			""")
	List<AlbumPhotoCount> countByAlbumIds(@Param("albumIds") Collection<Long> albumIds);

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
