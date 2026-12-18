package com.meonjeobom.app.data

import com.google.gson.JsonParser
import com.meonjeobom.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

// ---------- 서버 모양 (docs/api.md "사고 대응") ----------

data class Source(val label: String, val at: String?)
data class Finding(val text: String, val source: Source?)
/** state: 연락 사다리 같은 단계형 첫 칸만 (DONE · NOW · NEXT · SKIPPED) */
data class FirstItem(val name: String, val detail: String?, val lat: Double?, val lng: Double?, val tel: String?, val source: Source?, val state: String? = null)
data class First(val title: String, val items: List<FirstItem>, val chosen: String?)
data class AgentLane(val agent: String, val label: String, val state: String, val headline: String?, val findings: List<Finding>)
data class RoleCard(
    val roleId: Long, val title: String, val detail: String?, val due: String?, val suggested: Long?, val suggestedName: String?,
    val assignee: Long?, val assigneeName: String?, val state: String, val declined: List<Long>?, val note: String?,
)
data class DecisionOption(val key: String, val title: String, val burden: Long, val burdenLabel: String, val notes: List<String>, val sources: List<Source>)
data class DecisionCard(
    val decisionId: Long, val question: String, val why: String?, val options: List<DecisionOption>,
    val votes: Map<String, String>, val state: String, val decided: String?,
)
data class Deadline(val title: String, val due: String?, val dueLabel: String?, val owner: Long?, val ownerName: String?, val done: Boolean, val source: Source?)
data class CostItem(val item: String, val total: Long, val insurance: Long, val support: Long, val self: Long)
data class Covered(val insurer: String?, val coverage: String, val amount: Long, val note: String?)
data class Support(val id: String?, val name: String, val amount: Long, val status: String?, val timing: String?, val source: Source?)
data class Facts(
    val estimate: Long, val items: List<CostItem>, val insurance: List<Covered>, val support: List<Support>,
    val insuranceTotal: Long, val supportTotal: Long, val net: Long,
)
data class Contribution(val guardianId: Long, val name: String, val kind: String, val days: Int?, val amount: Long?, val worth: Long)
data class SplitShare(val guardianId: Long, val name: String, val amount: Long)
data class Split(val method: String, val plan: List<SplitShare>, val agreed: List<Long>, val state: String, val explain: String?)
data class Money(val facts: Facts, val contributions: List<Contribution>, val split: Split?, val note: String?)
data class TimelineItem(val at: String, val who: String, val text: String)
data class FamilyMember(val id: Long, val name: String, val relation: String?, val lives: String?)

data class Incident(
    val incidentId: Long, val seniorId: Long, val seniorName: String, val type: String, val typeLabel: String, val admitted: Boolean,
    val stage: String, val running: Boolean, val openedAt: String, val openedBy: String?, val note: String?, val hospital: String?,
    val dischargeDate: String?, val first: First?, val agents: List<AgentLane>, val medCard: String?,
    val roles: List<RoleCard>, val decisions: List<DecisionCard>, val deadlines: List<Deadline>,
    val money: Money?, val family: List<FamilyMember>, val timeline: List<TimelineItem>,
    val orchestrator: Orchestrator? = null,
    val warning: IncidentWarning? = null,
    val rehab: Rehab? = null,
) {
    fun lane(agent: String): AgentLane? = agents.firstOrNull { it.agent == agent }
}

/** 퇴원 뒤 재활 연결 (치료·회복 에이전트). chosen: 가족이 고른 장소 (고르기 전 null). places: 복지부 지정 재활의료기관·재택의료·방문간호 */
data class Rehab(val chosen: String?, val places: List<FirstItem>, val roadmap: List<String>)

/** 안부전화 에이전트의 위험 신호 경고 (판정은 서버 코드 규칙, 진단이 아니라 경고) */
data class IncidentWarning(
    val level: String, val title: String, val signs: List<String>?, val quotes: List<String>?, val action: String?,
    val note: String?, val source: String?, val via: String?, val at: String?,
)

/** 종합 에이전트: 왜 이 순서인지, 누가 누구 결과를 받아 움직이는지, 다시 짠 기록 */
data class OrchStep(val id: String, val agent: String, val agentLabel: String, val `when`: String, val whenLabel: String, val needs: List<String>, val state: String)
data class OrchHandoff(val from: String, val fromLabel: String, val to: String, val toLabel: String, val what: String)
data class Orchestrator(val label: String, val headline: String, val trigger: String, val playbook: String, val steps: List<OrchStep>, val handoffs: List<OrchHandoff>, val events: List<String>)

data class Consent(val basic: Boolean, val health: Boolean, val insurance: Boolean, val callSummary: Boolean, val notice: String?)
/** 지병·알레르기 찾기 결과. 지병은 code에 KCD-8 코드 */
/** 위치 공유: 부모님이 켜고, 보여 줄 자녀를 고른다 */
data class LocMember(val id: Long, val name: String, val relation: String?, val canSee: Boolean)
data class LocShare(val on: Boolean, val family: List<LocMember>, val updatedAt: String?)
data class LocPoint(val lat: Double, val lng: Double, val accuracy: Double?, val at: String, val source: String)
data class LocMap(val shared: Boolean, val visible: Boolean, val message: String?, val seniorName: String?,
                  val homeLat: Double?, val homeLng: Double?, val last: LocPoint?, val trail: List<LocPoint>, val viewerNames: List<String>,
                  /** 평소 범위 (이탈 감지 규칙, 예측 AI 아님): km 반경 · basis 어떻게 정했는지 */
                  val usual: UsualRange? = null)
data class UsualRange(val km: Double, val basis: String, val days: Int, val points: Int)

data class CatalogItem(val name: String, val code: String?, val group: String)
data class Health(
    val medicines: List<String>?, val conditions: List<String>?, val allergies: List<String>?, val hospital: String?,
    val bloodType: String? = null, val careGrade: String? = null,
)
/** 자녀 앱 설정 (부모님마다, 가족이 같이 씀) */
data class FamilySettings(val retryMinutes: Int, val contactOrder: List<Long>, val contactNames: List<String>, val handoffMinutes: Int)
/** 부모님 '오늘 할 일' (서버에 날마다 저장) */
data class TodayView(
    val date: String, val medicines: List<String>, val medsTaken: List<String>, val feel: String?, val exercise: Boolean, val recovering: Boolean,
    val schedule: Map<String, List<String>>? = null,
)
/** 복약표 + 식약처 DUR 대조 (자녀 앱) */
data class MedCaution(val med: String, val ingredient: String, val why: String)
data class MedPair(val a: String, val b: String, val why: String)
data class MedCheck(val elderly: List<MedCaution>, val pairs: List<MedPair>, val live: Boolean, val source: String)
data class MedView(val schedule: Map<String, List<String>>, val check: MedCheck)
data class RecoveryDay(val date: String, val medsTaken: Int, val medsTotal: Int, val feel: String?, val exercise: Boolean, val recorded: Boolean)
/** 회복 경과 리포트 (예방 에이전트, 숫자는 서버 코드가 센다) */
data class RecoveryReport(
    val from: String, val to: String, val medsTaken: Int, val medsExpected: Int, val adherence: Int, val feel: Map<String, Int>,
    val exerciseDays: Int, val recordedDays: Int, val days: List<RecoveryDay>, val flags: List<String>, val headline: String, val source: String,
)
/** 행정 에이전트 신청서 초안. mine 칸(주민번호·연락처·계좌)은 서버에 없고 가족이 서류에 직접 적는다 */
data class FormField(val label: String, val value: String?, val mine: Boolean)
data class FormDraft(
    val formId: String, val title: String, val office: String, val how: String, val deadline: String, val fields: List<FormField>,
    val attachments: List<String>, val reason: String, val aiWritten: Boolean, val submittedBy: String?, val submittedAt: String?,
    /** 가족이 '맡기기'를 눌러 행정 에이전트가 대신 보낸 기록 (시연: 실제 기관에는 안 나감) */
    val sentBy: String? = null, val sentAt: String? = null, val receipt: String? = null,
    /** 근거 원문 (복지로 · 한국사회보장정보원) */
    val basis: List<FormBasis>? = null,
)
data class FormBasis(val text: String, val source: String, val link: String?)
/** 집 낙상 위험 점검: 가족 답 → 서버 코드가 점수·고칠 곳·도와주는 곳 */
data class HomeItem(val id: String, val room: String, val question: String, val weight: Int, val fix: String, val aid: Boolean)
data class HomeCheckResult(val items: List<HomeItem>, val answers: Map<String, Boolean>, val score: Int, val level: String,
                           val fixes: List<String>, val helpers: List<String>, val summary: String, val example: Boolean, val note: String?)
/** 두뇌 체조: 문제·정답·채점은 서버 코드. 점수는 진단이 아니다 */
data class BrainQuestion(val id: String, val kind: String, val text: String, val options: List<String>)
data class BrainToday(val date: String, val questions: List<BrainQuestion>, val answered: Map<String, String>, val correct: Set<String>, val done: Boolean, val note: String?)
data class BrainAnswerResult(val correct: Boolean, val right: String, val say: String, val today: BrainToday)
data class BrainDayScore(val date: String, val score: Int, val example: Boolean)
data class BrainReport(val days: List<BrainDayScore>, val average: Double, val trend: String, val flag: String?, val note: String?)
/** 완료 보고서 (가족만): 다섯 에이전트가 한 일을 차례로 */
data class ReportSection(val agent: String, val title: String, val lines: List<String>)
data class IncidentReport(val incidentId: Long, val title: String, val createdAt: String?, val sections: List<ReportSection>, val note: String?)
/** 주소 검색 결과: label 보여 줄 주소 · region "서울 중구" */
data class AddressHit(val label: String, val jibun: String?, val region: String, val dong: String?, val lat: Double, val lng: Double)
data class SeniorWho(val name: String, val doing: String)
data class InsuranceLine(val text: String, val docs: List<String>)
data class SeniorIncident(
    val incidentId: Long, val typeLabel: String, val headline: String, val sub: String?,
    val who: List<SeniorWho>, val insurance: List<InsuranceLine>, val moneyLine: String?, val recovering: Boolean = false,
    val alert: String? = null,
)
data class Policy(val insurer: String?, val product: String, val version: String?, val kind: String?, val silsonGeneration: Int?, val coverageCount: Int)

/** who: BUDDY(봄이) · PARENT(부모님) */
data class BuddyMsg(val who: String, val text: String, val at: String)
data class BuddyView(val messages: List<BuddyMsg>, val quick: List<String>?, val pendingRelay: String?, val emergency: Boolean)
/** 실종 신고 정보 한 장. key 가 있는 줄만 가족이 고친다 (clothes·height·features·places) */
data class SearchMember(val id: Long, val name: String, val relation: String?, val sharing: Boolean, val lat: Double?, val lng: Double?,
                        val at: String?, val kmToSenior: Double?, val role: String?, val me: Boolean)
data class SearchPlace(val name: String, val lat: Double?, val lng: Double?, val checked: Boolean, val by: String?, val at: String?,
                       val onSite: Boolean, val suggest: String?, val example: Boolean)
data class SearchSenior(val lat: Double?, val lng: Double?, val at: String?, val visible: Boolean, val message: String?)
data class SearchBoard(val incidentId: Long, val active: Boolean, val senior: SearchSenior, val members: List<SearchMember>,
                       val places: List<SearchPlace>, val brief: String?, val briefAt: String?, val briefs: Int, val note: String)
/** 심리고립 행정: 노인맞춤돌봄 신청 단계. stage 가 null 이면 아직 준비 전 */
/** 중재 역할 카드 '주민센터·복지관 담당' (맡았으면 accepted) */
data class CareOwner(val id: Long, val name: String, val accepted: Boolean)
data class CareStep(val title: String, val detail: String?, val state: String)
data class CustomCare(
    val incidentId: Long, val stage: String?, val using: Boolean, val eligibility: List<String>, val office: String?, val officeKm: Double?,
    val officeTel: String?, val provider: String?, val providerTel: String?, val assignee: Long?, val assigneeName: String?,
    val applyDate: String?, val visitDate: String?, val steps: List<CareStep>, val askAlso: List<String> = emptyList(), val note: String,
    val owner: CareOwner? = null,
)
/** 심리고립 비용: 받을 수 있는 정부 지원 (verdict CAN · CHECK · NO) · 동네 안부 서비스 */
data class SupportProgram(val id: String, val name: String, val what: String, val verdict: String, val verdictText: String, val amount: String?, val where: String, val source: String)
data class SupportLocal(val name: String, val org: String, val tel: String?, val source: String)
data class SupportGuide(val incidentId: Long, val income: String?, val question: String, val options: List<String>, val programs: List<SupportProgram>,
                        val local: List<SupportLocal>, val askAtOffice: List<String>, val note: String)
/** 심리고립 예방: 안부 주의 (동네 위험도 + 생활 신호가 끊긴 시간) */
data class WatchDong(val gu: String?, val dong: String?, val topPct: Int, val level: String, val text: String)
data class WatchCheck(val seniorId: Long, val dong: WatchDong?, val quietHours: Long?, val limitHours: Int, val crisis: List<String> = emptyList(),
                      val watch: Boolean, val reasons: List<String> = emptyList(), val message: String?, val sentAt: String?)
data class SocialPlace(val name: String, val kind: String, val addr: String?, val tel: String?, val km: Double,
                       val kinds: List<String> = emptyList(), val programs: List<String> = emptyList())
data class SocialMatch(val incidentId: Long, val stage: String?, val like: String?, val label: String?, val place: SocialPlace?,
                       val nearby: List<SocialPlace> = emptyList(), val assignee: Long?, val assigneeName: String?, val program: String?,
                       val callScript: String?, val steps: List<CareStep>, val note: String, val owner: CareOwner? = null)
data class MissingLine(val label: String, val value: String?, val blank: Boolean, val key: String?)
data class MissingAmber(val issued: Boolean, val text: String, val at: String?, val demo: Boolean)
data class MissingSheet(val incidentId: Long, val lines: List<MissingLine>, val blanks: Int, val sms: String, val fingerprint: Boolean,
                        val fingerprintNote: String, val amber: MissingAmber, val example: Boolean, val note: String)

/** kind: 전할 말 · 관찰 · 긴급 */
data class BuddyRelay(val id: Long, val at: String, val kind: String, val text: String)

private typealias Json = Map<String, @JvmSuppressWildcards Any>

interface IncidentService {
    @GET("api/guardian/parents/{seniorId}/incident")
    suspend fun open(@Path("seniorId") seniorId: Long): Response<Incident>

    @POST("api/guardian/parents/{seniorId}/incidents")
    suspend fun start(@Path("seniorId") seniorId: Long, @Body body: Json): Incident

    @PUT("api/guardian/incidents/{id}/type")
    suspend fun changeType(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/first/choose")
    suspend fun choose(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/roles/{roleId}/{action}")
    suspend fun role(@Path("id") id: Long, @Path("roleId") roleId: Long, @Path("action") action: String, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/decisions/{decisionId}/vote")
    suspend fun vote(@Path("id") id: Long, @Path("decisionId") decisionId: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/discharge")
    suspend fun discharge(@Path("id") id: Long, @Body body: Json): Incident

    /** 인지장애: 치매안심센터 검진 예약 날짜 */
    @POST("api/guardian/incidents/{id}/booked")
    suspend fun booked(@Path("id") id: Long, @Body body: Json): Incident

    /** 심리고립: 어머님과 연락이 닿았어요 → 연락 사다리 멈춤 */
    @POST("api/guardian/incidents/{id}/reached")
    suspend fun reached(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/found")
    suspend fun found(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/close")
    suspend fun close(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/money/split")
    suspend fun split(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/money/contributions")
    suspend fun contribute(@Path("id") id: Long, @Body body: Json): Incident

    @POST("api/guardian/incidents/{id}/money/split/agree")
    suspend fun agree(@Path("id") id: Long, @Body body: Json): Incident

    // 부모님 앱
    @GET("api/senior/{seniorId}/incident")
    suspend fun seniorIncident(@Path("seniorId") seniorId: Long): Response<SeniorIncident>

    @GET("api/senior/{seniorId}/consent")
    suspend fun consent(@Path("seniorId") seniorId: Long): Consent

    @PUT("api/senior/{seniorId}/consent")
    suspend fun saveConsent(@Path("seniorId") seniorId: Long, @Body body: Json): Consent

    @GET("api/senior/{seniorId}/location-share")
    suspend fun locationShare(@Path("seniorId") seniorId: Long): LocShare

    @PUT("api/senior/{seniorId}/location-share")
    suspend fun saveLocationShare(@Path("seniorId") seniorId: Long, @Body body: Json): LocShare

    @POST("api/senior/{seniorId}/location")
    suspend fun sendLocation(@Path("seniorId") seniorId: Long, @Body body: Json): LocPoint

    @GET("api/guardian/parents/{seniorId}/location")
    suspend fun parentLocation(@Path("seniorId") seniorId: Long, @Query("guardianId") guardianId: Long): LocMap

    @GET("api/senior/{seniorId}/health")
    suspend fun health(@Path("seniorId") seniorId: Long): Health

    @GET("api/catalog/conditions")
    suspend fun findConditions(@Query("q") q: String): List<CatalogItem>

    @GET("api/catalog/allergies")
    suspend fun findAllergies(@Query("q") q: String): List<CatalogItem>

    /** 약·지병 저장 (부모님 앱). 약 봉투 사진에서 읽은 약 이름만 보낸다 */
    @PUT("api/senior/{seniorId}/health")
    suspend fun saveHealth(@Path("seniorId") seniorId: Long, @Body body: Health): Health

    /** 약·지병 저장 (자녀 앱, 온보딩에서 대신 넣기) */
    @PUT("api/guardian/parents/{seniorId}/health")
    suspend fun saveHealthByGuardian(@Path("seniorId") seniorId: Long, @Body body: Health): Health

    @POST("api/senior/{seniorId}/insurance/demo")
    suspend fun demoInsurance(@Path("seniorId") seniorId: Long): List<Policy>

    /** 보험 앱 보장내용 캡처 → 서버가 Gemini 로 읽어 등록. 이미지는 서버에 남지 않는다 */
    @retrofit2.http.Multipart
    @POST("api/senior/{seniorId}/insurance/images")
    suspend fun uploadInsurance(@Path("seniorId") seniorId: Long, @retrofit2.http.Part images: List<okhttp3.MultipartBody.Part>): List<Policy>

    @GET("api/senior/{seniorId}/insurance")
    suspend fun insurance(@Path("seniorId") seniorId: Long): List<Policy>

    /** 자녀 앱에서 보험 올리기 (보험은 자녀 쪽에서만 넣는다) */
    @retrofit2.http.Multipart
    @POST("api/guardian/parents/{seniorId}/insurance/images")
    suspend fun uploadInsuranceByGuardian(@Path("seniorId") seniorId: Long, @retrofit2.http.Part images: List<okhttp3.MultipartBody.Part>): List<Policy>

    @POST("api/guardian/parents/{seniorId}/insurance/demo")
    suspend fun demoInsuranceByGuardian(@Path("seniorId") seniorId: Long): List<Policy>

    @GET("api/guardian/incidents/{id}/forms")
    suspend fun forms(@Path("id") id: Long): List<FormDraft>

    @POST("api/guardian/incidents/{id}/forms/{formId}/submitted")
    suspend fun formSubmitted(@Path("id") id: Long, @Path("formId") formId: String, @Body body: Json): List<FormDraft>

    /** 맡기기: 가족 승인 → 행정 에이전트가 대신 보냄 (시연) */
    @POST("api/guardian/incidents/{id}/forms/{formId}/approve")
    suspend fun formApprove(@Path("id") id: Long, @Path("formId") formId: String, @Body body: Json): List<FormDraft>

    @GET("api/guardian/parents/{seniorId}/home-check")
    suspend fun homeCheck(@Path("seniorId") seniorId: Long): HomeCheckResult

    @PUT("api/guardian/parents/{seniorId}/home-check")
    suspend fun saveHomeCheck(@Path("seniorId") seniorId: Long, @Body body: Map<String, Boolean>): HomeCheckResult

    @GET("api/senior/{seniorId}/brain")
    suspend fun brainToday(@Path("seniorId") seniorId: Long): BrainToday

    @POST("api/senior/{seniorId}/brain")
    suspend fun brainAnswer(@Path("seniorId") seniorId: Long, @Body body: Json): BrainAnswerResult

    @GET("api/guardian/parents/{seniorId}/brain")
    suspend fun brainReport(@Path("seniorId") seniorId: Long, @Query("days") days: Int = 7): BrainReport

    /** 완료 보고서 */
    @GET("api/guardian/incidents/{id}/report")
    suspend fun incidentReport(@Path("id") id: Long, @Query("guardianId") guardianId: Long): IncidentReport

    /** 실종: 경찰에게 들은 진행 상황 → 가족 모두에게 */
    /** 실종: 112 신고 정보 한 장 · 실종경보 확인 · 지문 사전등록 (가족만) */
    @GET("api/guardian/incidents/{id}/missing-sheet")
    suspend fun missingSheet(@Path("id") id: Long, @Query("guardianId") guardianId: Long): MissingSheet

    @GET("api/guardian/incidents/{id}/search")
    suspend fun searchBoard(@Path("id") id: Long, @Query("guardianId") guardianId: Long): SearchBoard

    @POST("api/guardian/incidents/{id}/search/me")
    suspend fun searchMe(@Path("id") id: Long, @Body body: Json): SearchBoard

    @POST("api/guardian/incidents/{id}/search/check")
    suspend fun searchCheck(@Path("id") id: Long, @Body body: Json): SearchBoard

    @GET("api/guardian/incidents/{id}/support")
    suspend fun support(@Path("id") id: Long): SupportGuide

    @GET("api/guardian/incidents/{id}/social")
    suspend fun social(@Path("id") id: Long): SocialMatch

    @POST("api/guardian/incidents/{id}/social/take")
    suspend fun socialTake(@Path("id") id: Long, @Body body: Json): SocialMatch

    @POST("api/guardian/incidents/{id}/social/found")
    suspend fun socialFound(@Path("id") id: Long, @Body body: Json): SocialMatch

    @POST("api/guardian/incidents/{id}/social/joined")
    suspend fun socialJoined(@Path("id") id: Long, @Body body: Json): SocialMatch

    @POST("api/guardian/incidents/{id}/support/answer")
    suspend fun supportAnswer(@Path("id") id: Long, @Body body: Json): SupportGuide

    @GET("api/guardian/incidents/{id}/custom-care")
    suspend fun customCare(@Path("id") id: Long): CustomCare

    @POST("api/guardian/incidents/{id}/custom-care/apply")
    suspend fun customCareApply(@Path("id") id: Long, @Body body: Json): CustomCare

    @POST("api/guardian/incidents/{id}/custom-care/applied")
    suspend fun customCareApplied(@Path("id") id: Long, @Body body: Json): CustomCare

    @POST("api/guardian/incidents/{id}/missing-sheet")
    suspend fun saveMissingSheet(@Path("id") id: Long, @Body body: Json): MissingSheet

    @POST("api/guardian/incidents/{id}/police")
    suspend fun police(@Path("id") id: Long, @Body body: Json): Incident

    @GET("api/senior/{seniorId}/today")
    suspend fun today(@Path("seniorId") seniorId: Long): TodayView

    @POST("api/senior/{seniorId}/today")
    suspend fun markToday(@Path("seniorId") seniorId: Long, @Body body: Json): TodayView

    @GET("api/guardian/parents/{seniorId}/medications")
    suspend fun medications(@Path("seniorId") seniorId: Long): MedView

    @GET("api/guardian/parents/{seniorId}/recovery")
    suspend fun recovery(@Path("seniorId") seniorId: Long): RecoveryReport

    @GET("api/guardian/parents/{seniorId}/settings")
    suspend fun settings(@Path("seniorId") seniorId: Long): FamilySettings

    @PUT("api/guardian/parents/{seniorId}/settings")
    suspend fun saveSettings(@Path("seniorId") seniorId: Long, @Body body: Json): FamilySettings

    /** 실제 주소 고르기 (서버가 카카오로 찾는다). 503 이면 직접 적게 */
    @GET("api/catalog/address")
    suspend fun findAddress(@Query("q") q: String): List<AddressHit>

    @POST("api/guardian/incidents/{id}/messages")
    suspend fun message(@Path("id") id: Long, @Body body: Json): Incident

    // 말벗 봄이 (P07)
    @GET("api/senior/{seniorId}/buddy")
    suspend fun buddy(@Path("seniorId") seniorId: Long): BuddyView

    @POST("api/senior/{seniorId}/buddy")
    suspend fun buddySay(@Path("seniorId") seniorId: Long, @Body body: Json): BuddyView

    @POST("api/senior/{seniorId}/buddy/relay")
    suspend fun buddyRelay(@Path("seniorId") seniorId: Long, @Body body: Json): BuddyView

    @POST("api/senior/{seniorId}/buddy/decline")
    suspend fun buddyDecline(@Path("seniorId") seniorId: Long): BuddyView

    /** 자녀 앱: 봄이가 전한 말 */
    @GET("api/guardian/parents/{seniorId}/watch")
    suspend fun watch(@Path("seniorId") seniorId: Long): WatchCheck

    @GET("api/guardian/parents/{seniorId}/buddy-notes")
    suspend fun buddyNotes(@Path("seniorId") seniorId: Long): List<BuddyRelay>
}

/** 이 폰이 누구인지. 시연 가구: 어머니 1, 자녀 101 민지 · 102 민수 · 103 민서 (설정 탭에서 바꾼다) */
object Session {
    const val seniorId = 1L
    val guardianId = MutableStateFlow(101L)
    /** 긴급 알림 화면을 이미 띄운 사고 */
    var alarmShownFor = 0L
    /** 가입 화면에서 넣은 값 (시연: 서버에 보내지 않고 화면에만 쓴다) */
    var phone = ""
    var myName = "김민지"
    /** 초대 코드로 들어온 형제: 가족 연결 단계를 건너뛴다 */
    var inviteCode = ""
    /** 형제 초대 코드 (시연: 한 번 만들어 둔다) */
    val familyInvite: String get() = prefs?.getString("invite", null) ?: run {
        val c = (1..6).map { "ABCDEFGHJKMNPQRSTUVWXYZ23456789".random() }.joinToString("")
        prefs?.edit()?.putString("invite", c)?.apply(); c
    }
    /** 휴대폰 알림 받기 (설정에서 끄고 켬) */
    var notify: Boolean
        get() = prefs?.getBoolean("notify", true) ?: true
        set(v) { prefs?.edit()?.putBoolean("notify", v)?.apply() }

    private var prefs: android.content.SharedPreferences? = null
    private var appContext: android.content.Context? = null


    /** 앱을 다시 켜도 로그인한 역할로 바로 들어가게 폰에 적어 둔다 */
    fun init(context: android.content.Context) {
        val p = context.getSharedPreferences("session", android.content.Context.MODE_PRIVATE)
        prefs = p
        appContext = context.applicationContext
        guardianId.value = p.getLong("guardianId", 101L)
        myName = p.getString("name", "김민지") ?: "김민지"
    }

    /** "guardian" · "parent" · 아직 가입 전이면 null */
    fun role(): String? = prefs?.getString("role", null)

    fun signIn(role: String) {
        prefs?.edit()?.putString("role", role)?.putString("name", myName)?.apply()
        appContext?.let { Push.register(it) }
    }

    fun setGuardian(id: Long) {
        guardianId.value = id
        prefs?.edit()?.putLong("guardianId", id)?.apply()
    }

    fun signOut() { prefs?.edit()?.clear()?.apply() }
}

fun body(vararg pairs: Pair<String, Any?>): Map<String, Any> {
    val m = HashMap<String, Any>()
    for ((k, v) in pairs) if (v != null) m[k] = v
    return m
}

/** 서버가 준 이유(400·409 의 error)를 그대로 보여 준다 */
fun errorMessage(e: Throwable): String {
    if (e is HttpException) {
        val text = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val msg = runCatching { JsonParser.parseString(text).asJsonObject.get("error").asString }.getOrNull()
        return msg ?: "서버 오류 (${e.code()})"
    }
    return "서버에 연결하지 못했어요"
}

/**
 * 진행 중인 사고 하나. 2초마다 다시 읽는다 (SSE 대신 폴링).
 * 버튼은 act 로 보낸다: 응답으로 온 사고 화면을 바로 반영하고, 실패하면 message 에 이유를 담는다.
 */
object IncidentStore {
    val api: IncidentService by lazy {
        Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL).addConverterFactory(GsonConverterFactory.create())
            // 보험 캡처 읽기는 수십 초 걸릴 수 있다
            .client(okhttp3.OkHttpClient.Builder().readTimeout(java.time.Duration.ofSeconds(120)).writeTimeout(java.time.Duration.ofSeconds(60)).build())
            .build()
            .create(IncidentService::class.java)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _incident = MutableStateFlow<Incident?>(null)
    val incident: StateFlow<Incident?> = _incident
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    private var job: Job? = null

    /** 미리보기·테스트용: 서버 없이 화면에 사고를 넣는다 */
    fun preview(incident: Incident?) { _incident.value = incident }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                refresh()
                delay(2000)
            }
        }
    }

    suspend fun refresh() {
        runCatching { api.open(Session.seniorId) }
            .onSuccess { r -> if (r.isSuccessful) _incident.value = r.body() }
    }

    fun act(after: () -> Unit = {}, call: suspend (IncidentService, Long) -> Incident) {
        if (busy.value) return
        busy.value = true
        scope.launch {
            runCatching { call(api, Session.guardianId.value) }
                .onSuccess { _incident.value = if (it.stage == "CLOSED") null else it; message.value = null; launch(Dispatchers.Main) { after() } }
                .onFailure { message.value = errorMessage(it); refresh() }
            busy.value = false
        }
    }

    /** 입구: 사고가 없으면 열고, 부모님 SOS 로 이미 열려 있으면 종류만 바꾼다 */
    fun report(type: String, note: String?, hospital: String?, after: () -> Unit) {
        val cur = _incident.value
        act(after) { api, me ->
            when {
                cur == null -> api.start(Session.seniorId, body("guardianId" to me, "type" to type, "note" to note, "hospital" to hospital))
                cur.type != type -> api.changeType(cur.incidentId, body("guardianId" to me, "type" to type, "note" to note, "hospital" to hospital))
                else -> cur
            }
        }
    }
}
