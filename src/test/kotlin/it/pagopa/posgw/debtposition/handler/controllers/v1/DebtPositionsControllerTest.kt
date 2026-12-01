package it.pagopa.posgw.debtposition.handler.controllers.v1

import it.gov.pagopa.noticenumber.exception.AppErrorCodeMessageEnum
import it.gov.pagopa.noticenumber.exception.AppException
import it.pagopa.generated.posgw.debtposition.handler.api.DebtPositionsApi
import it.pagopa.generated.posgw.debtposition.handler.model.*
import it.pagopa.generated.posgw.gpd.model.PaymentPositionModelV3Dto
import it.pagopa.posgw.debtposition.handler.client.GpdClient
import it.pagopa.posgw.debtposition.handler.exception.GpdClientException
import it.pagopa.posgw.debtposition.handler.exceptionhandler.ExceptionHandler
import it.pagopa.posgw.debtposition.handler.services.DebtPositionsService
import java.time.LocalDateTime
import java.util.*
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.BDDMockito
import org.mockito.Mockito
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import reactor.core.publisher.Mono

class DebtPositionsControllerTest {

    private val serviceMock: DebtPositionsService = Mockito.mock(DebtPositionsService::class.java)
    private lateinit var controller: DebtPositionsController
    private lateinit var webTestClient: WebTestClient

    private val orgFiscalCode = "12345678901"
    private val correlationId: UUID = UUID.randomUUID()

    private inline fun <reified T> any(): T = Mockito.any<T>()

    @BeforeEach
    fun setUp() {
        controller = DebtPositionsController(serviceMock)
        webTestClient =
            WebTestClient.bindToController(controller).controllerAdvice(ExceptionHandler()).build()
    }

    private fun buildSampleDebtPositionRequestDtoWithoutIuv(): DebtPositionRequestDto {
        val transferItem =
            TransferItemDto(
                amount = 1000L,
                remittanceInformation = "/RFB/02000100000012345/CNR/ROSMRI87A04H501K/TXT/Causale",
                iban = "IT0000000000000000000000000",
                category = "9/0101100SP/")

        val debtor =
            DebtorDto(
                type = DebtorDto.Type.F, fiscalCode = "ROSMRI87A04H501K", fullName = "Mario Rossi")

        val installment =
            InstallmentDetailDto(
                transferList = listOf(transferItem),
                description = "Test Payment Description",
                navGenerationDetails = NavWithoutProvidedIuvDto(),
                dueDate = LocalDateTime.now())

        return DebtPositionRequestDto(
            companyName = "Comune di Fantasia",
            iupd = "IUPD-2024-XYZ-001",
            officeName = "Ufficio Anagrafe",
            switchToExpired = false,
            debtor = debtor,
            paymentOption = PaymentOptionDto(installment = installment))
    }

    private fun buildSampleDebtPositionRequestDtoWithIuv(): DebtPositionRequestDto {
        val transferItem =
            TransferItemDto(
                amount = 1000L,
                remittanceInformation = "/RFB/02000100000012345/CNR/ROSMRI87A04H501K/TXT/Causale",
                iban = "IT0000000000000000000000000",
                category = "9/0101100SP/")

        val debtor =
            DebtorDto(
                type = DebtorDto.Type.F, fiscalCode = "ROSMRI87A04H501K", fullName = "Mario Rossi")

        val installment =
            InstallmentDetailDto(
                transferList = listOf(transferItem),
                description = "Test Payment Description",
                navGenerationDetails = NavWithProvidedIuvDto(iuv = "02000100000012345"),
                dueDate = LocalDateTime.now())

        return DebtPositionRequestDto(
            companyName = "Comune di Fantasia",
            iupd = "IUPD-2024-XYZ-001",
            officeName = "Ufficio Anagrafe",
            switchToExpired = false,
            debtor = debtor,
            paymentOption = PaymentOptionDto(installment = installment))
    }

    private val expectedResponse =
        DebtPositionResponseDto(
            creditorInstitutionFiscalCode = orgFiscalCode,
            noticeNumber = "302000100000012345",
            iuv = "02000100000012345",
            iupd = "IUPD-2024-XYZ-001",
            status = DebtPositionResponseDto.Status.VALID)

    // Mockito matchers return null, which Kotlin rejects for non-null parameters
    private fun anyRequest(): DebtPositionRequestDto {
        ArgumentMatchers.any(DebtPositionRequestDto::class.java)
        return buildSampleDebtPositionRequestDtoWithoutIuv()
    }

    private fun eqNonNull(value: String): String {
        ArgumentMatchers.eq(value)
        return value
    }

    private fun serviceReturns(
        result: Mono<DebtPositionResponseDto>,
    ) {
        BDDMockito.given(
                serviceMock.createDebtPosition(
                    ArgumentMatchers.anyString(),
                    anyRequest(),
                    ArgumentMatchers.any(),
                    ArgumentMatchers.any()))
            .willReturn(result)
    }

    private fun postCreate(
        correlationHeader: String? = correlationId.toString(),
        body: Any,
    ): WebTestClient.ResponseSpec {
        val request = webTestClient.post().uri("/debt-positions/{orgFiscalCode}", orgFiscalCode)
        if (correlationHeader != null) request.header("x-correlation-id", correlationHeader)
        return request.contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange()
    }

    @Test
    fun `createDebtPosition direct call returns 200 with the service response with provided IUV`() =
        runTest {
            val body = buildSampleDebtPositionRequestDtoWithIuv()
            serviceReturns(Mono.just(expectedResponse))
            val response = controller.createDebtPosition(correlationId, orgFiscalCode, body, true)

            assertEquals(HttpStatus.OK, response.statusCode)
            assertEquals(expectedResponse, response.body)
        }

    @Test
    fun `createDebtPosition direct call returns 200 with the service response without provided IUV`() =
        runTest {
            val body = buildSampleDebtPositionRequestDtoWithoutIuv()
            serviceReturns(Mono.just(expectedResponse))
            val response = controller.createDebtPosition(correlationId, orgFiscalCode, body, true)

            assertEquals(HttpStatus.OK, response.statusCode)
            assertEquals(expectedResponse, response.body)
        }

    @Test
    fun `createDebtPosition direct call propagates the service error`() = runTest {
        val error =
            GpdClientException(
                description = "GPD failed",
                httpStatusCode = HttpStatus.BAD_GATEWAY,
                operation = "CREATE_DEBT_POSITION",
                organizationFiscalCode = orgFiscalCode)
        serviceReturns(Mono.error(error))

        val thrown =
            assertThrows<GpdClientException> {
                controller.createDebtPosition(
                    correlationId,
                    orgFiscalCode,
                    buildSampleDebtPositionRequestDtoWithoutIuv(),
                    true)
            }
        assertEquals(error, thrown)
    }

    @Test
    fun `POST createDebtPosition returns 200 and the debt position data with provided IUV`() {
        serviceReturns(Mono.just(expectedResponse))

        postCreate(body = buildSampleDebtPositionRequestDtoWithIuv())
            .expectStatus()
            .isOk
            .expectBody()
            .jsonPath("$.creditorInstitutionFiscalCode")
            .isEqualTo(orgFiscalCode)
            .jsonPath("$.noticeNumber")
            .isEqualTo("302000100000012345")
            .jsonPath("$.iuv")
            .isEqualTo("02000100000012345")
            .jsonPath("$.iupd")
            .isEqualTo("IUPD-2024-XYZ-001")
            .jsonPath("$.status")
            .isEqualTo("VALID")
    }

    @Test
    fun `POST createDebtPosition returns 200 and the debt position data without provided IUV`() {
        val body = buildSampleDebtPositionRequestDtoWithoutIuv()
        serviceReturns(Mono.just(expectedResponse))

        postCreate(body = body)
            .expectStatus()
            .isOk
            .expectBody()
            .jsonPath("$.creditorInstitutionFiscalCode")
            .isEqualTo(orgFiscalCode)
            .jsonPath("$.noticeNumber")
            .isEqualTo("302000100000012345")
            .jsonPath("$.iuv")
            .isEqualTo("02000100000012345")
            .jsonPath("$.iupd")
            .isEqualTo("IUPD-2024-XYZ-001")
            .jsonPath("$.status")
            .isEqualTo("VALID")
    }

    @Test
    fun `POST createDebtPosition calls the service with path, correlation id and publication with provided IUV`() {
        val body = buildSampleDebtPositionRequestDtoWithIuv()
        serviceReturns(Mono.just(expectedResponse))

        postCreate(body = body).expectStatus().isOk

        val requestCaptor = ArgumentCaptor.forClass(DebtPositionRequestDto::class.java)
        Mockito.verify(serviceMock)
            .createDebtPosition(
                eqNonNull(orgFiscalCode),
                requestCaptor.capture() ?: body,
                ArgumentMatchers.eq(true),
                ArgumentMatchers.eq(correlationId.toString()))
        assertEquals("IUPD-2024-XYZ-001", requestCaptor.value.iupd)
    }

    @Test
    fun `POST createDebtPosition calls the service with path, correlation id and publication without provided IUV`() {
        val body = buildSampleDebtPositionRequestDtoWithoutIuv()
        serviceReturns(Mono.just(expectedResponse))

        postCreate(body = body).expectStatus().isOk

        val requestCaptor = ArgumentCaptor.forClass(DebtPositionRequestDto::class.java)
        Mockito.verify(serviceMock)
            .createDebtPosition(
                eqNonNull(orgFiscalCode),
                requestCaptor.capture() ?: body,
                ArgumentMatchers.eq(true),
                ArgumentMatchers.eq(correlationId.toString()))
        assertEquals("IUPD-2024-XYZ-001", requestCaptor.value.iupd)
    }

    @Test
    fun `POST createDebtPosition returns the GPD error status and problem json`() {
        serviceReturns(
            Mono.error(
                GpdClientException(
                    description = "GPD failed",
                    httpStatusCode = HttpStatus.CONFLICT,
                    operation = "CREATE_DEBT_POSITION",
                    organizationFiscalCode = orgFiscalCode)))

        postCreate(body = buildSampleDebtPositionRequestDtoWithoutIuv())
            .expectStatus()
            .isEqualTo(HttpStatus.CONFLICT)
            .expectBody()
            .jsonPath("$.title")
            .isEqualTo("GPD Invocation exception")
            .jsonPath("$.status")
            .isEqualTo(409)
            .jsonPath("$.detail")
            .isEqualTo("GPD failed")
    }

    @Test
    fun `POST createDebtPosition returns 503 when the notice number cannot be generated`() {
        val body = buildSampleDebtPositionRequestDtoWithoutIuv()
        serviceReturns(
            Mono.error(
                AppException(
                    AppErrorCodeMessageEnum.GENERATION_MAX_RETRIES_REACHED, 3, orgFiscalCode)))

        postCreate(body = body)
            .expectStatus()
            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
            .expectBody()
            .jsonPath("$.status")
            .isEqualTo(503)
    }

    @Test
    fun `POST createDebtPosition returns 500 on unexpected errors`() {
        val body = buildSampleDebtPositionRequestDtoWithoutIuv()

        serviceReturns(Mono.error(IllegalStateException("boom")))
        postCreate(body = body)
            .expectStatus()
            .is5xxServerError
            .expectBody()
            .jsonPath("$.detail")
            .isEqualTo("Unexpected error while processing the request")
    }

    @Test
    fun `POST createDebtPosition returns 400 when the correlation id header is missing`() {
        val body = buildSampleDebtPositionRequestDtoWithoutIuv()
        postCreate(correlationHeader = null, body = body).expectStatus().isBadRequest

        Mockito.verify(serviceMock, Mockito.never())
            .createDebtPosition(
                ArgumentMatchers.anyString(),
                anyRequest(),
                ArgumentMatchers.any(),
                ArgumentMatchers.any())
    }

    @Test
    fun `POST createDebtPosition returns 400 when the correlation id is not a UUID`() {
        postCreate(
                correlationHeader = "not-a-uuid",
                body = buildSampleDebtPositionRequestDtoWithoutIuv())
            .expectStatus()
            .isBadRequest
    }

    @Test
    fun `POST createDebtPosition returns 400 when the body is malformed`() {
        postCreate(body = """{"iupd": "missing required fields"}""").expectStatus().isBadRequest
    }

    private fun rawBody(navGenerationMode: String, navGenerationDetails: String?) =
        """
        {
          "companyName": "Comune di Fantasia",
          "iupd": "IUPD-2024-XYZ-001",
          "officeName": "Ufficio Anagrafe",
          "switchToExpired": false,
          "debtor": {"type": "F", "fiscalCode": "ROSMRI87A04H501K", "fullName": "Mario Rossi"},
          "paymentOption": {
            "installment": {
              "navGenerationMode": "$navGenerationMode",
              ${navGenerationDetails?.let { "\"navGenerationDetails\": $it," }.orEmpty()}
              "description": "Test Payment Description",
              "dueDate": "2030-12-31T23:59:59Z",
              "transferList": [
                {
                  "amount": 1000,
                  "remittanceInformation": "Causale",
                  "iban": "IT0000000000000000000000000",
                  "category": "9/0101100SP/"
                }
              ]
            }
          }
        }
        """

    private fun navDetailsReceivedByService(
        body: String
    ): InstallmentDetailNavGenerationDetailsDto {
        serviceReturns(Mono.just(expectedResponse))
        postCreate(body = body).expectStatus().isOk

        val captor = ArgumentCaptor.forClass(DebtPositionRequestDto::class.java)
        Mockito.verify(serviceMock)
            .createDebtPosition(
                eqNonNull(orgFiscalCode),
                captor.capture() ?: buildSampleDebtPositionRequestDtoWithoutIuv(),
                ArgumentMatchers.any(),
                ArgumentMatchers.any())
        return captor.value.paymentOption.installment.navGenerationDetails
    }

    @Test
    fun `POST createDebtPosition reads navGenerationDetails with provided IUV`() {
        val details =
            navDetailsReceivedByService(
                rawBody(
                    "TO_CREATE_PROVIDED_IUV",
                    """{"type": "TO_CREATE_PROVIDED_IUV", "iuv": "02000100000012345"}"""))

        assertEquals(
            NavWithProvidedIuvDto(type = "TO_CREATE_PROVIDED_IUV", iuv = "02000100000012345"),
            details)
    }

    @Test
    fun `POST createDebtPosition reads navGenerationDetails without provided IUV`() {
        val details = navDetailsReceivedByService(rawBody("TO_CREATE", """{"type": "TO_CREATE"}"""))

        assertEquals(NavWithoutProvidedIuvDto(), details)
    }

    @Test
    fun `POST createDebtPosition returns 400 when navGenerationDetails is not valid`() {
        val invalidDetails =
            listOf(
                null,
                "null",
                "{}",
                """{"type": "UNKNOWN"}""",
                """{"iuv": "02000100000012345"}""",
                """{"type": "TO_CREATE_PROVIDED_IUV"}""",
                """{"type": "TO_CREATE_PROVIDED_IUV", "iuv": ""}""",
                """{"type": "TO_CREATE_PROVIDED_IUV", "iuv": "020001000000123456"}""")

        invalidDetails.forEach {
            postCreate(body = rawBody("TO_CREATE_PROVIDED_IUV", it)).expectStatus().isBadRequest
        }

        Mockito.verify(serviceMock, Mockito.never())
            .createDebtPosition(
                ArgumentMatchers.anyString(),
                anyRequest(),
                ArgumentMatchers.any(),
                ArgumentMatchers.any())
    }

    @Test
    fun `POST invalidateDebtPosition returns 204 when passed correct path parameters`() = runTest {
        val correlationId = UUID.randomUUID()
        val iupd = "IUPD-2024-XYZ-001"
        val orgFiscalCode = "43212938433"

        Mockito.`when`(serviceMock.invalidateDebtPosition(any(), any(), any()))
            .thenReturn(Mono.just(PaymentPositionModelV3Dto()))

        webTestClient
            .post()
            .uri(DebtPositionsApi.PATH_INVALIDATE_DEBT_POSITION, orgFiscalCode, iupd)
            .contentType(MediaType.APPLICATION_JSON)
            .header("x-correlation-id", correlationId.toString())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.NO_CONTENT)
    }

    @Test
    fun `POST invalidateDebtPosition returns the GPD error status and problem json when throwing GpdClientException`() {
        val iupd = "IUPD-2024-XYZ-001"
        val exc1 =
            GpdClientException(
                "Mocked not found",
                HttpStatus.NOT_FOUND,
                GpdClient.Companion.Operation.INVALIDATE_DEBT_POSITION.toString(),
                orgFiscalCode)
        val exc2 =
            GpdClientException(
                "Mocked bad request",
                HttpStatus.BAD_REQUEST,
                GpdClient.Companion.Operation.INVALIDATE_DEBT_POSITION.toString(),
                orgFiscalCode)
        val exc3 =
            GpdClientException(
                "Mocked internal server error",
                HttpStatus.INTERNAL_SERVER_ERROR,
                GpdClient.Companion.Operation.INVALIDATE_DEBT_POSITION.toString(),
                orgFiscalCode)

        Mockito.`when`(serviceMock.invalidateDebtPosition(any(), any(), any()))
            .thenThrow(exc1)
            .thenThrow(exc2)
            .thenThrow(exc3)

        val client =
            webTestClient
                .post()
                .uri(DebtPositionsApi.PATH_INVALIDATE_DEBT_POSITION, orgFiscalCode, iupd)
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-correlation-id", correlationId.toString())

        listOf(exc1, exc2, exc3).forEach {
            client
                .exchange()
                .expectStatus()
                .isEqualTo(it.httpStatusCode)
                .expectBody()
                .jsonPath("$.title")
                .isEqualTo("GPD Invocation exception")
                .jsonPath("$.detail")
                .isEqualTo(it.description)
                .jsonPath("$.status")
                .isEqualTo(it.httpStatusCode.value())
        }
    }
}
