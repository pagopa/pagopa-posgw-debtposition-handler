package it.pagopa.posgw.debtposition.handler.client

import io.netty.handler.timeout.ReadTimeoutException
import it.pagopa.generated.posgw.debtposition.handler.model.DebtPositionRequestDto
import it.pagopa.generated.posgw.debtposition.handler.model.DebtorDto
import it.pagopa.generated.posgw.debtposition.handler.model.InstallmentDetailDto
import it.pagopa.generated.posgw.debtposition.handler.model.NavWithProvidedIuvDto
import it.pagopa.generated.posgw.debtposition.handler.model.PaymentOptionDto
import it.pagopa.generated.posgw.debtposition.handler.model.TransferItemDto
import it.pagopa.generated.posgw.gpd.api.DebtPositionActionsAPIApi
import it.pagopa.generated.posgw.gpd.api.DebtPositionsAPIInstallmentsAndPaymentOptionsManagerApi
import it.pagopa.generated.posgw.gpd.model.PaymentPositionModelV3Dto
import it.pagopa.posgw.debtposition.handler.client.GpdClient.Companion.Operation
import it.pagopa.posgw.debtposition.handler.exception.GpdClientException
import it.pagopa.posgw.debtposition.handler.gpdPosition
import it.pagopa.posgw.debtposition.handler.mapper.toPaymentPosition
import java.net.URI
import java.time.LocalDateTime
import kotlin.test.assertEquals
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.TestPropertySource
import org.springframework.web.reactive.function.client.WebClientRequestException
import org.springframework.web.reactive.function.client.WebClientResponseException
import reactor.core.publisher.Mono
import reactor.test.StepVerifier
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@TestPropertySource(locations = ["classpath:application.test.properties"])
class GpdClientTest {

    val gpdInvalidateClient: DebtPositionActionsAPIApi = mock()
    val gpdCreateClient: DebtPositionsAPIInstallmentsAndPaymentOptionsManagerApi = mock()

    val gpdClient: GpdClient = GpdClient(gpdInvalidateClient, gpdCreateClient)

    @Value("\${gpd.apiKey}") lateinit var apiKey: String
    @Value("\${gpd.uri}") lateinit var gpdUri: String
    @Autowired lateinit var realGpdInvalidateClient: DebtPositionActionsAPIApi
    @Autowired
    lateinit var realGpdCreateClient: DebtPositionsAPIInstallmentsAndPaymentOptionsManagerApi

    @Test
    fun `Should create a debt position successfully`() {
        val paymentPosition = gpdPosition()

        given(
                gpdCreateClient.createPosition(
                    "test-fiscalcode", paymentPosition, true, "test-request-id"))
            .willReturn(Mono.just(paymentPosition))

        StepVerifier.create(
                gpdClient.createDebtPosition(
                    "test-fiscalcode", paymentPosition, true, "test-request-id"))
            .expectNext(paymentPosition)
            .verifyComplete()
    }

    @Test
    fun `Should invalidate a debt position successfully`() {
        val paymentPosition = gpdPosition()

        given(
                gpdInvalidateClient.invalidatePosition(
                    "test-fiscalcode", paymentPosition.iupd, "test-request-id"))
            .willReturn(Mono.just(paymentPosition))

        StepVerifier.create(
                gpdClient.invalidateDebtPosition("test-fiscalcode", "test-iupd", "test-request-id"))
            .expectNext(paymentPosition)
            .verifyComplete()
    }

    private fun webClientError(status: Int) =
        WebClientResponseException.create(
            status, "GPD error", HttpHeaders.EMPTY, byteArrayOf(), null)

    private fun createFailsWith(
        error: Throwable
    ): StepVerifier.FirstStep<PaymentPositionModelV3Dto> {
        given(gpdCreateClient.createPosition(anyString(), anyPosition(), any(), any()))
            .willReturn(Mono.error(error))
        return StepVerifier.create(
            gpdClient.createDebtPosition("test-fiscalcode", gpdPosition(), true, "test-request-id"))
    }

    // Mockito matchers return null, which Kotlin rejects for non-null parameters
    private fun anyPosition(): PaymentPositionModelV3Dto {
        any(PaymentPositionModelV3Dto::class.java)
        return gpdPosition()
    }

    private fun invalidateFailsWith(
        error: Throwable
    ): StepVerifier.FirstStep<PaymentPositionModelV3Dto> {
        given(gpdInvalidateClient.invalidatePosition(anyString(), anyString(), any()))
            .willReturn(Mono.error(error))
        return StepVerifier.create(
            gpdClient.invalidateDebtPosition("test-fiscalcode", "test-iupd", "test-request-id"))
    }

    private fun StepVerifier.FirstStep<PaymentPositionModelV3Dto>.expectGpdError(
        status: HttpStatus,
        description: String
    ) {
        expectErrorMatches {
                it is GpdClientException &&
                    it.toRestException().httpStatusCode == status &&
                    it.toRestException().description == description
            }
            .verify()
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 404, 409, 422])
    fun `Should map 4xx to conflict when creating a debt position`(status: Int) {
        createFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.CONFLICT,
                "Client error while invoking GPD for operation ${Operation.CREATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403])
    fun `Should map 401 and 403 to internal server error when creating a debt position`(
        status: Int
    ) {
        createFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Error communicating with GPD for operation ${Operation.CREATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @ParameterizedTest
    @ValueSource(ints = [500, 502, 503, 504])
    fun `Should map 5xx to bad gateway when creating a debt position`(status: Int) {
        createFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.CREATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @Test
    fun `Should map non HTTP errors to bad gateway when creating a debt position`() {
        createFailsWith(RuntimeException("Unexpected error"))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.CREATE_DEBT_POSITION}")
    }

    @Test
    fun `Should map request errors without response to bad gateway when creating a debt position`() {
        createFailsWith(
                WebClientRequestException(
                    ReadTimeoutException.INSTANCE,
                    HttpMethod.POST,
                    URI.create(gpdUri),
                    HttpHeaders.EMPTY))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.CREATE_DEBT_POSITION}")
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 409, 422])
    fun `Should map 4xx to conflict when invalidating a debt position`(status: Int) {
        invalidateFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.CONFLICT,
                "Client error while invoking GPD for operation ${Operation.INVALIDATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @ParameterizedTest
    @ValueSource(ints = [404])
    fun `Should map 404 to not found error when invalidating a debt position`(status: Int) {
        invalidateFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.NOT_FOUND,
                "Debt position not found in GPD for operation ${Operation.INVALIDATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403])
    fun `Should map 401 and 403 to internal server error when invalidating a debt position`(
        status: Int
    ) {
        invalidateFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Error communicating with GPD for operation ${Operation.INVALIDATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @ParameterizedTest
    @ValueSource(ints = [500, 502, 503, 504])
    fun `Should map 5xx to bad gateway when invalidating a debt position`(status: Int) {
        invalidateFailsWith(webClientError(status))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.INVALIDATE_DEBT_POSITION} with status code from GPD ${HttpStatus.valueOf(status)}")
    }

    @Test
    fun `Should map non HTTP errors to bad gateway when invalidating a debt position`() {
        invalidateFailsWith(RuntimeException("Unexpected error"))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.INVALIDATE_DEBT_POSITION}")
    }

    @Test
    fun `Should map request errors without response to bad gateway when invalidating a debt position`() {
        invalidateFailsWith(
                WebClientRequestException(
                    ReadTimeoutException.INSTANCE,
                    HttpMethod.POST,
                    URI.create(gpdUri),
                    HttpHeaders.EMPTY))
            .expectGpdError(
                HttpStatus.BAD_GATEWAY,
                "Unexpected error while invoking GPD for operation ${Operation.INVALIDATE_DEBT_POSITION}")
    }

    @Test
    fun `Should map a refused connection to bad gateway`() {
        // no server is listening on the configured GPD port
        val realClient = GpdClient(realGpdInvalidateClient, realGpdCreateClient)

        StepVerifier.create(
                realClient.invalidateDebtPosition("test-fiscalcode", "test-iupd", "request-id"))
            .expectErrorMatches {
                it is GpdClientException &&
                    it.toRestException().httpStatusCode == HttpStatus.BAD_GATEWAY
            }
            .verify()
    }

    @Test
    fun `Should inject api key header when making request to GPD service`() {
        val server = MockWebServer()
        server.start(URI.create(gpdUri).port)
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"iupd":"test-iupd","companyName":"test","paymentOption":[]}""")
                .build())
        val realClient = GpdClient(realGpdInvalidateClient, realGpdCreateClient)

        StepVerifier.create(
                realClient.invalidateDebtPosition(
                    "test-fiscalcode", "test-iupd", "test-request-id"))
            .expectNextMatches { it.iupd == "test-iupd" }
            .verifyComplete()

        assertEquals(apiKey, server.takeRequest().headers["Ocp-Apim-Subscription-Key"])
        server.close()
    }

    @Test
    fun `Should send the expected JSON to GPD and parse the response`() {
        val server = MockWebServer()
        server.start(URI.create(gpdUri).port)
        server.enqueue(
            MockResponse.Builder()
                .code(201)
                .addHeader("Content-Type", "application/json")
                .body(GPD_RESPONSE)
                .build())
        val position = debtPositionRequest().toPaymentPosition("12345678901", NAV)
        val realClient = GpdClient(realGpdInvalidateClient, realGpdCreateClient)

        val response =
            realClient
                .createDebtPosition("12345678901", position, true, "test-request-id")
                .block()!!

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/organizations/12345678901/debtpositions", request.url.encodedPath)
        assertEquals("toPublish=true", request.url.query)

        val sent = json.readTree(request.body!!.utf8())
        val installment = "/paymentOption/0/installments/0"
        assertEquals("IUPD-1", sent.at("/iupd").asString())
        assertEquals(NAV, sent.at("$installment/nav").asString())
        assertEquals(1500L, sent.at("$installment/amount").asLong())
        assertEquals("1", sent.at("$installment/transfer/0/idTransfer").asString())
        assertEquals("2", sent.at("$installment/transfer/1/idTransfer").asString())
        assertEquals("k1", sent.at("$installment/installmentMetadata/0/key").asString())
        assertEquals("v1", sent.at("$installment/installmentMetadata/0/value").asString())

        val responseInstallment = response.paymentOption[0].installments[0]
        assertEquals(PaymentPositionModelV3Dto.Status.VALID, response.status)
        assertEquals(NAV, responseInstallment.nav)
        assertEquals(LocalDateTime.of(2026, 12, 31, 23, 59, 59), responseInstallment.dueDate)
        assertEquals("1", responseInstallment.transfer!![0].idTransfer.value)
        assertEquals("k1", responseInstallment.installmentMetadata!!.single().key)
        server.close()
    }

    private val json = JsonMapper()

    private fun debtPositionRequest() =
        DebtPositionRequestDto(
            companyName = "Comune di Fantasia",
            iupd = "IUPD-1",
            officeName = "Ufficio Anagrafe",
            switchToExpired = true,
            debtor = DebtorDto(DebtorDto.Type.F, "ROSMRI87A04H501K", "Mario Rossi"),
            paymentOption =
                PaymentOptionDto(
                    InstallmentDetailDto(
                        transferList =
                            listOf(
                                TransferItemDto(1000L, "causale 1", "IT01", "9/0101100SP/"),
                                TransferItemDto(500L, "causale 2", "IT02", "9/0101100SP/")),
                        navGenerationDetails = NavWithProvidedIuvDto(iuv = NAV.substring(1)),
                        description = "Test",
                        dueDate = LocalDateTime.of(2026, 12, 31, 23, 59, 59),
                        installmentMetadata = mapOf("k1" to "v1"))))

    private companion object {
        const val NAV = "302000100000012345"

        val GPD_RESPONSE =
            """
            {"iupd": "IUPD-1", "companyName": "Comune di Fantasia", "status": "VALID",
             "paymentOption": [{
               "debtor": {"type": "F", "fiscalCode": "ROSMRI87A04H501K", "fullName": "Mario Rossi"},
               "installments": [{
                 "iuv": "02000100000012345", "nav": "$NAV", "amount": 1500,
                 "description": "Test", "dueDate": "2026-12-31T23:59:59",
                 "transfer": [{"idTransfer": "1", "amount": 1000, "remittanceInformation": "causale 1",
                               "category": "9/0101100SP/"}],
                 "installmentMetadata": [{"key": "k1", "value": "v1"}]}]}]}
            """
    }
}
