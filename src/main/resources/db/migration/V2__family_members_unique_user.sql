-- 회원은 가족 하나에만 속한다. 가입·생성 요청이 동시에 와도 두 가족에 들어가지 않도록 DB에서 막는다.
ALTER TABLE `family_members` ADD CONSTRAINT `uk_family_members_user_id` UNIQUE (`user_id`);
