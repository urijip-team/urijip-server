package com.urijip.server.place.repository;

import java.util.List;
import java.util.Optional;

import com.urijip.server.place.entity.Place;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaceRepository extends JpaRepository<Place, Long> {

	// 수정·삭제할 행을 잠가(FOR UPDATE) 읽는다. 같은 요청이 동시에 오면 뒤의 요청은 앞의 요청이 끝난 뒤의 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Place e where e.id = :id")
	Optional<Place> findForUpdateById(@Param("id") Long id);

	// 가족 행을 잠근 뒤 최신 장소 수를 센다. 일반 조회는 트랜잭션에서 처음 읽은 때의 스냅샷을 볼 수 있어 잠금 읽기(FOR SHARE)로 센다.
	@Query(value = "select count(*) from places where family_id = :familyId for share", nativeQuery = true)
	long countByFamilyIdForShare(@Param("familyId") Long familyId);

	List<Place> findByFamilyIdOrderByIdAsc(Long familyId);

	@Modifying
	@Query("delete from Place p where p.family.id = :familyId")
	int deleteByFamilyId(@Param("familyId") Long familyId);

}
