-- 같은 대상의 신고를 찾는 쿼리(관리자 처리, 회원의 신고 이력)가 테이블 전체를 읽지 않게 한다.
-- 신고를 처리할 때 이 인덱스로 같은 대상의 신고만 잠근다(AdminReportService.handle).
CREATE INDEX `idx_reports_target` ON `reports` (`target_type`, `target_id`);
