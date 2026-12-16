package com.urijip.server.family.service;

import com.urijip.server.global.security.FamilySubscriptionRevoker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

// 가족을 나간 회원이 그 가족의 채팅·위치를 계속 받지 않도록 구독을 지운다. 나가기가 롤백되면 지우지 않는다.
@Component
@RequiredArgsConstructor
public class FamilySubscriptionCleaner {

	private final FamilySubscriptionRevoker familySubscriptionRevoker;

	@TransactionalEventListener
	public void onMemberLeft(FamilyMemberLeftEvent event) {
		familySubscriptionRevoker.revoke(event.familyId(), event.userId());
	}

}
