-- 일정 제목 최대 길이를 100자에서 50자로 줄인다.
-- 팀에서 50자로 정했고, AI 일정 초안(#25)도 제목을 50자로 자른다. Schedule.TITLE_MAX_LENGTH와 같게 둔다.
-- 이 파일 전에는 일정을 만드는 API가 없어서 50자를 넘는 제목이 들어 있지 않다.
ALTER TABLE schedules ALTER COLUMN title TYPE VARCHAR(50);
