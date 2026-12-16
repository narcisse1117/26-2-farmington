# 화면 목록 (49개)

그림: `docs/design/NN_<ID>.png` (390pt 폭, 2배 해상도). 원본 캔버스: https://claude.ai/artifact/8rfiqbXGHHoJmMF566BSgw
구현 상태 (12/16): 49개 모두 앱에 있음 (`android/.../ui/v2/`). 가입 01~15는 시연용 로그인(서버에 보내지 않음), 28·45·26·24와 43의 리포트는 예시 값, 나머지는 서버 데이터.
우선순위: **P0** 시연 경로, 실제 서버 데이터로 동작 · **P1** 화면은 만들되 고정 데이터 · **P2** 시간 남으면.

| # | ID | 화면 | 앱 | 우선 | 라우트(제안) | API |
| --- | --- | --- | --- | --- | --- | --- |
| 01 | Main | 시작 화면 | 공통 | P1 | `start` | |
| 02 | A02_Permission | 권한 안내 (바텀시트) | 공통 | P1 | `permission` | |
| 03 | A03_Phone | 휴대폰 번호 | 공통 | P1 | `auth/phone` | 기존 로그인 |
| 04 | A03_Code | 인증번호 | 공통 | P1 | `auth/code` | 기존 로그인 |
| 05 | A05_Terms | 서비스 이용 동의 | 공통 | P1 | `terms` | |
| 06 | A04_Role | 누가 쓰나요 | 공통 | P0 | `role` | |
| 07 | C00_Me | 프로필 입력 | 자녀 | P1 | `guardian/me` | 기존 가입 |
| 08 | A06_Welcome | 환영 | 자녀 | P1 | `guardian/welcome` | |
| 09 | A07_Intro | 서비스 소개 | 자녀 | P1 | `guardian/intro` | |
| 10 | C01_Parent | 부모님 정보 | 자녀 | P1 | `guardian/onboard/parent` | 기존 가족 연결 |
| 11 | C01_Info | 건강 정보 (사진 한 번에) | 자녀 | P1 | `guardian/onboard/health` | PUT health |
| 12 | C01_Family | 형제 초대 | 자녀 | P1 | `guardian/onboard/family` | 기존 초대 |
| 13 | C01_Connect | 어머니 폰 연결 | 자녀 | P1 | `guardian/onboard/connect` | 기존 가족 코드 |
| 14 | P00_Code | 가족 코드 입력 | 부모님 | P1 | `parent/code` | 기존 |
| 15 | P00_Confirm | 가족 확인 | 부모님 | P1 | `parent/confirm` | |
| 16 | P01_Consent | 항목별 동의 | 부모님 | P0 | `parent/consent` | GET/PUT consent |
| 17 | P01_Health | 약과 지병 | 부모님 | P1 | `parent/health` | |
| 18 | P02_Insurance | 보험 등록 | 부모님 | P1 | `parent/insurance` | 데모 보험 넣기 |
| 19 | P03_Home | 평소 홈 (도와주세요·괜찮아요·말벗) | 부모님 | P0 | `parent` | POST sos |
| 20 | C02_Home | 평소 홈 (위험 요약) | 자녀 | P0 | `guardian` (탭 홈) | 기존 + 진행 중 사고 |
| 21 | C14_Feed | 가족 피드 | 자녀 | P1 | `guardian/feed` (탭 가족) | |
| 22 | C15_CallLog | AI 통화 요약 | 자녀 | P1 | `guardian/calls` | 기존 통화 기록 |
| 23 | C02_Parent | 어머니 정보 | 자녀 | P1 | `guardian/parent` | consent·health·insurance |
| 24 | C02_Alerts | 알림 | 자녀 | P2 | `guardian/alerts` | |
| 25 | C02_Settings | 설정 | 자녀 | P1 | `guardian/settings` (탭 설정) | 기존 통화 시각 |
| 26 | P07_Buddy | AI 말벗 | 부모님 | P2 | `parent/buddy` | |
| 27 | P08_LockCard | 잠금화면 응급 카드 | 부모님 | P2 | (위젯/알림) | |
| 28 | C13_Fall | 낙상 감지 알림 | 자녀 | P2 | `guardian/fall` | (워치 연동은 로드맵) |
| 29 | C02_Alarm | 긴급 알림 ('도와주세요') | 자녀 | P0 | `guardian/alarm` | 진행 중 사고 |
| 30 | P04_SOS | 도와주세요 누른 뒤 | 부모님 | P0 | `parent/sos` | |
| 31 | C03_Report | 상황 알리기 (입구 4개) | 자녀 | P0 | `guardian/report` | |
| 32 | C03_Detail | 다치시거나 아프세요 (메모·체크리스트) | 자녀 | P0 | `guardian/report/detail` | POST incidents |
| 33 | C04_Incident | 사고 화면 (첫 칸·에이전트 레인) | 자녀 | P0 | `guardian/incident` (탭 사고) | GET incident (3초 폴링) |
| 34 | C04_Approve | 승인과 진행 기록 | 자녀 | P1 | `guardian/incident/timeline` | incident.timeline |
| 35 | C05_Briefing | 브리핑과 역할 | 자녀 | P0 | `guardian/incident/roles` | roles accept/decline/done |
| 36 | C06_Decision | 결정 카드 | 자녀 | P0 | `guardian/incident/decision` | discharge, vote |
| 37 | C07_Money | 비용과 분담 | 자녀 | P0 | `guardian/incident/money` | incident.money |
| 38 | C18_CostTable | 비용 비교표 | 자녀 | P1 | `guardian/incident/cost-table` | incident.money (항목별) |
| 39 | C08_Split | 분담안 | 자녀 | P0 | `guardian/incident/split` | split, agree |
| 40 | C19_Claim | 보험과 영수증 | 자녀 | P2 | `guardian/incident/claim` | |
| 41 | C09_Deadline | 마감 타임라인 | 자녀 | P0 | `guardian/incident/deadlines` | incident.deadlines |
| 42 | P05_Status | 사고 중 지금 상황 | 부모님 | P0 | `parent/status` | GET senior incident |
| 43 | C16_Recovery | 회복 관리 | 자녀 | P1 | `guardian/recovery` (탭 회복) | |
| 44 | C17_Rehab | 재활 프로그램 추천 | 자녀 | P1 | `guardian/recovery/rehab` | CARE 에이전트 결과 |
| 45 | C21_HomeCheck | 집 낙상 위험 점검 | 자녀 | P2 | `guardian/recovery/home` | |
| 46 | P06_Recovery | 회복 기간 홈 | 부모님 | P1 | `parent` (회복 중 상태) | |
| 47 | C10_Prevent | 회복과 예방 | 자녀 | P0 | `guardian/incident/prevent` | PREVENT 에이전트 결과 |
| 48 | C12_Close | 사고 마무리 | 자녀 | P1 | `guardian/incident/close` | |
| 49 | C11_Missing | 실종 사고 화면 | 자녀 | P0 | `guardian/incident` (type=MISSING) | 같은 사고 화면, 레인만 다름 |

## 시연 경로 (P0, 이 순서로 눌러 본다)

부모님 폰: 19 평소 홈 → '도와주세요' → 30 알렸어요
자녀 폰: 29 긴급 알림 → 31 상황 알리기 → 32 다치시거나 아프세요 → 33 사고 화면(에이전트 레인이 차례로 완료) → 35 브리핑·역할 → (퇴원 통보) 36 결정 카드 → 37 비용과 분담 → 39 분담안 → 41 마감 → 47 예방
부모님 폰: 42 지금 상황 (형제 분담은 안 보임)
Q&A: 31에서 '어디 계신지 몰라요' → 49 실종 화면 (COST·CARE 건너뜀)

## 디자인 토큰 (v2)

- 바탕 `#FFFFFF`, 카드 `#F9FAFB` (테두리 없음, 모서리 20), 구분선 `#EEF0F3`
- 글자 `#191F28`, 보조 `#4E5968`, 회색 `#6B7684`, 흐림 `#8B95A1`
- 파랑(주요) `#3182F6`, 연파랑 바탕 `#E8F3FF`/`#F2F8FF`, 테두리 `#90C2FF`
- 초록 `#16A34A` (칩 `#E8F7EE`/`#0E7A43`), 주황 칩 `#FFF4E5`/`#A35400`, 빨강 `#E42939` (칩 `#FFEEEE`/`#D22030`), 회색 칩 `#F2F4F6`/`#5B6573`
- 버튼: 높이 56, 모서리 18, 굵게 17. 보조 버튼 `#F2F4F6` 바탕 `#333D4B` 글자
- 제목 27 굵게(자간 -0.6), 섹션 제목 16 굵게, 본문 15, 보조 14, 출처 칩 12 (`#F2F4F6` 바탕, 모서리 8)
- 부모님 화면: 본문 16~18, 버튼 62~72, 도와주세요 버튼 높이 270 빨강
- 시작·서비스 소개 히어로: 베이지 그라데이션 `#FAE8D6 → #F8E4D0`, 캐릭터 자리는 반투명 흰 박스(이미지 들어갈 자리)
- 아바타: 지 `#3182F6`, 수 `#8B7E6A`, 서 `#6E8A84` (30dp 원)
- 글꼴: Pretendard 또는 Noto Sans KR
