-- 한 회원은 같은 대상에 처리를 기다리는(PENDING) 신고를 하나만 가질 수 있다. 신고가 동시에 와도 두 번 저장되지 않게 DB에서 막는다.
-- 처리·반려된 신고는 마지막 키 부분이 NULL이 되어 제약에 걸리지 않으므로 다시 신고할 수 있다.
CREATE UNIQUE INDEX `uk_reports_pending_target`
	ON `reports` (`reporter_id`, `target_type`, `target_id`, (IF(`status` = 'PENDING', 1, NULL)));
