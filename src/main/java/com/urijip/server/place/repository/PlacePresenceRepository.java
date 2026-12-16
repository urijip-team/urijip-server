package com.urijip.server.place.repository;

import java.time.LocalDateTime;
import java.util.List;

import com.urijip.server.place.entity.PlacePresence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlacePresenceRepository extends JpaRepository<PlacePresence, Long> {

	@Query("select p.place.id from PlacePresence p where p.user.id = :userId")
	List<Long> findPlaceIdsByUserId(@Param("userId") Long userId);

	// 이미 있으면 넣지 않는다. 넣었으면 1, 이미 있었으면(또는 장소가 그새 지워졌으면) 0이다.
	// 같은 회원의 위치가 동시에 들어와도 유니크 제약 오류로 위치 저장까지 실패하지 않게 한다.
	// 네이티브 쿼리라 Auditing을 거치지 않으므로 created_at을 직접 넘긴다.
	@Modifying
	@Query(value = """
			insert ignore into place_presences (place_id, user_id, created_at)
			values (:placeId, :userId, :createdAt)
			""", nativeQuery = true)
	int insertIfAbsent(@Param("placeId") Long placeId, @Param("userId") Long userId,
			@Param("createdAt") LocalDateTime createdAt);

	@Modifying
	@Query("delete from PlacePresence p where p.place.id = :placeId and p.user.id = :userId")
	int deleteByPlaceIdAndUserId(@Param("placeId") Long placeId, @Param("userId") Long userId);

	@Modifying
	@Query("delete from PlacePresence p where p.place.id = :placeId")
	int deleteByPlaceId(@Param("placeId") Long placeId);

	@Modifying
	@Query("delete from PlacePresence p where p.place.id in (select pl.id from Place pl where pl.family.id = :familyId)")
	int deleteByFamilyId(@Param("familyId") Long familyId);

	@Modifying
	@Query("""
			delete from PlacePresence p
			where p.user.id = :userId and p.place.id in (select pl.id from Place pl where pl.family.id = :familyId)
			""")
	int deleteByFamilyIdAndUserId(@Param("familyId") Long familyId, @Param("userId") Long userId);

}
