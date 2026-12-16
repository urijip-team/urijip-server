package com.urijip.server.family.service;

/**
 * 회원이 가족을 나가거나 내보내졌을 때 같은 트랜잭션 안에서 발행된다. 마지막 멤버가 나가 가족이 삭제될 때도 발행된다.
 */
public record FamilyMemberLeftEvent(Long familyId, Long userId) {
}
