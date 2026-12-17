package com.urijip.server.report.repository;

import com.urijip.server.report.entity.ReportTargetType;

// 신고 하나의 대상. 엔티티를 영속성 컨텍스트에 올리지 않고 대상만 읽을 때 쓴다.
public interface ReportTarget {

	ReportTargetType getTargetType();

	Long getTargetId();

}
