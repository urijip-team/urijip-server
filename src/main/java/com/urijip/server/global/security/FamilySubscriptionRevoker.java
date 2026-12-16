package com.urijip.server.global.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.AbstractBrokerMessageHandler;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.broker.SubscriptionRegistry;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpSubscription;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

/**
 * 회원이 가족을 나가면 그 회원의 {@code /sub/family/{familyId}/...} 구독을 서버에서 지운다.
 * 구독할 때만 멤버인지 검사하므로({@link StompAuthChannelInterceptor}) 지우지 않으면 나간 뒤에도 채팅·위치를 계속 받는다.
 * 연결은 끊지 않는다. 이 서버의 연결만 보므로 서버를 여러 대 띄우면 바꿔야 한다.
 */
@Component
public class FamilySubscriptionRevoker {

	private final SimpUserRegistry simpUserRegistry;
	private final SimpleBrokerMessageHandler brokerMessageHandler;

	public FamilySubscriptionRevoker(SimpUserRegistry simpUserRegistry,
			@Qualifier("simpleBrokerMessageHandler") AbstractBrokerMessageHandler brokerMessageHandler) {
		this.simpUserRegistry = simpUserRegistry;
		this.brokerMessageHandler = (SimpleBrokerMessageHandler) brokerMessageHandler;
	}

	public void revoke(Long familyId, Long userId) {
		SimpUser user = simpUserRegistry.getUser(userId.toString());
		if (user == null) {
			return;
		}
		String prefix = "/sub/family/" + familyId + "/";
		SubscriptionRegistry subscriptionRegistry = brokerMessageHandler.getSubscriptionRegistry();
		for (SimpSession session : user.getSessions()) {
			for (SimpSubscription subscription : session.getSubscriptions()) {
				if (subscription.getDestination().startsWith(prefix)) {
					subscriptionRegistry.unregisterSubscription(unsubscribe(session.getId(), subscription.getId()));
				}
			}
		}
	}

	private Message<byte[]> unsubscribe(String sessionId, String subscriptionId) {
		SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.UNSUBSCRIBE);
		accessor.setSessionId(sessionId);
		accessor.setSubscriptionId(subscriptionId);
		return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
	}

}
