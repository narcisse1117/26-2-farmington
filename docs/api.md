# API 초안 (틀)

기획 확정 전 임시 목록. 앱·대시보드·서버가 이 문서를 기준으로 맞춤.

| 사용처 | 메서드 | 경로 | 설명 |
| --- | --- | --- | --- |
| 부모 앱 | POST | /api/senior/{seniorId}/sos | 신고 버튼 |
| 자녀 앱 | GET | /api/guardian/parents/{seniorId}/status | 부모 상태 |
| 관제 | GET | /api/ops/households | 관할 가구 목록 |
| 관제 | GET | /api/ops/stream | 실시간 이벤트 (SSE) |

TODO: 기획 확정 후 항목 추가, 인증 방식 결정
