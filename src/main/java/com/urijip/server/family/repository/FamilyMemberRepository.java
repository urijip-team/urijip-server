package com.urijip.server.family.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.urijip.server.family.entity.FamilyMember;
import com.urijip.server.family.entity.FamilyRole;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FamilyMemberRepository extends JpaRepository<FamilyMember, Long> {

	// 가족 행을 잠근 뒤 최신 멤버 수를 센다. 일반 조회는 트랜잭션에서 처음 읽은 때의 스냅샷을 볼 수 있어 잠금 읽기(FOR SHARE)로 센다.
	@Query(value = "select count(*) from family_members where family_id = :familyId for share", nativeQuery = true)
	long countByFamilyIdForShare(@Param("familyId") Long familyId);

	boolean existsByUserId(Long userId);

	boolean existsByFamilyIdAndUserId(Long familyId, Long userId);

	long countByFamilyId(Long familyId);

	// 여러 가족의 멤버 수를 쿼리 한 번으로 센다. 멤버가 없는 가족은 결과에 없다.
	@Query("""
			select m.family.id as familyId, count(m) as memberCount
			from FamilyMember m
			where m.family.id in :familyIds
			group by m.family.id
			""")
	List<FamilyMemberCount> countByFamilyIds(@Param("familyIds") Collection<Long> familyIds);

	long countByFamilyIdAndUserIdIn(Long familyId, Collection<Long> userIds);

	boolean existsByFamilyIdAndUserIdAndRole(Long familyId, Long userId, FamilyRole role);

	@EntityGraph(attributePaths = "family")
	Optional<FamilyMember> findFirstByUserId(Long userId);

	// 엔티티를 영속성 컨텍스트에 올리지 않고 가족 id만 읽는다. 뒤에서 멤버 행을 잠가 읽을 때 미리 읽어 둔 옛 값이 섞이지 않게 한다.
	@Query("select m.family.id from FamilyMember m where m.user.id = :userId")
	Optional<Long> findFamilyIdByUserId(@Param("userId") Long userId);

	// 가족 행을 잠근 뒤 멤버 행을 잠가(FOR UPDATE) 읽는다. 일반 조회와 달리 다른 요청이 커밋한 최신 값을 본다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from FamilyMember m where m.family.id = :familyId and m.user.id = :userId")
	Optional<FamilyMember> findForUpdateByFamilyIdAndUserId(@Param("familyId") Long familyId,
			@Param("userId") Long userId);

	@EntityGraph(attributePaths = "user")
	List<FamilyMember> findByFamilyIdOrderByJoinedAtAscIdAsc(Long familyId);

	@EntityGraph(attributePaths = {"family", "user"})
	Optional<FamilyMember> findByFamilyIdAndUserId(Long familyId, Long userId);

}
