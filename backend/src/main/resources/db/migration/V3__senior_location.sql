-- 부모님 집 좌표 (자녀가 넣은 주소를 카카오로 바꾼 값). 관제 지도와 가까운 응급실 고르기에 쓴다.
ALTER TABLE senior ADD COLUMN lat DOUBLE PRECISION;
ALTER TABLE senior ADD COLUMN lng DOUBLE PRECISION;
-- 도로명 주소 + 동·호수가 60자를 넘을 수 있어 넓힌다
ALTER TABLE senior ALTER COLUMN address SET DATA TYPE VARCHAR(120);
