package it.pagopa.posgw.debtposition.handler.services

import it.gov.pagopa.noticenumber.config.NoticeNumberProperties
import it.gov.pagopa.noticenumber.service.NoticeNumberGeneratorService
import it.pagopa.generated.posgw.debtposition.handler.model.DebtPositionRequestDto
import it.pagopa.generated.posgw.debtposition.handler.model.DebtPositionResponseDto
import it.pagopa.generated.posgw.debtposition.handler.model.InstallmentDetailDto
import it.pagopa.posgw.common.utils.LogTracingUtils
import it.pagopa.posgw.debtposition.handler.client.GpdClient
import it.pagopa.posgw.debtposition.handler.exception.RestApiException
import it.pagopa.posgw.debtposition.handler.mapper.toPaymentPosition
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

@Service
class DebtPositionsService(
    private val gpdClient: GpdClient,
    private val noticeNumberGeneratorService: NoticeNumberGeneratorService,
    private val noticeNumberProperties: NoticeNumberProperties
) {

    val logger: Logger = LoggerFactory.getLogger(javaClass.name)

    fun createDebtPosition(
        organizationFiscalCode: String,
        debtPositionRequestDto: DebtPositionRequestDto,
        toPublish: Boolean?,
        xRequestId: String?
    ): Mono<DebtPositionResponseDto> =
        Mono.just(debtPositionRequestDto.paymentOption.installment)
            .flatMap { installment ->
                val navGenerationDetails = installment.navGenerationDetails
                when (installment.navGenerationMode) {
                    InstallmentDetailDto.NavGenerationMode.TO_CREATE_PROVIDED_IUV ->
                        if (navGenerationDetails == null) {
                            Mono.error(
                                badRequest(
                                    "navGenerationDetails is required when navGenerationMode is TO_CREATE_PROVIDED_IUV"))
                        } else {
                            Mono.just(
                                noticeNumberProperties.auxDigit.toString() +
                                    navGenerationDetails.iuv)
                        }
                    InstallmentDetailDto.NavGenerationMode.TO_CREATE ->
                        if (navGenerationDetails != null) {
                            Mono.error(
                                badRequest(
                                    "navGenerationDetails must not be provided when navGenerationMode is TO_CREATE"))
                        } else {
                            Mono.fromCallable {
                                    noticeNumberGeneratorService
                                        .generateNoticeNumber(organizationFiscalCode)
                                        .noticeNumber
                                }
                                .subscribeOn(Schedulers.boundedElastic())
                        }
                }
            }
            .map { nav ->
                Pair(nav, debtPositionRequestDto.toPaymentPosition(organizationFiscalCode, nav))
            }
            .flatMap { (nav, paymentPositionModelV3Dto) ->
                gpdClient
                    .createDebtPosition(
                        organizationFiscalCode, paymentPositionModelV3Dto, toPublish, xRequestId)
                    .map {
                        Pair(nav, it)
                    }
            }
            .map { (nav, paymentPositionModelV3Dto) ->
                if (paymentPositionModelV3Dto.status != null)
                    DebtPositionResponseDto(
                        organizationFiscalCode,
                        nav,
                        nav.substring(1),
                        debtPositionRequestDto.iupd,
                        DebtPositionResponseDto.Status.forValue(
                            paymentPositionModelV3Dto.status.value))
                else
                    DebtPositionResponseDto(
                        organizationFiscalCode, nav, nav.substring(1), debtPositionRequestDto.iupd)
            }
            .doOnSuccess { _ ->
                LogTracingUtils.loggerTracingUtils()
                    .dependency(LogTracingUtils.GPD_DEPENDENCY)
                    .details(
                        mapOf(
                            "organization_fiscal_code" to organizationFiscalCode,
                        ))
                    .success()
                    .logInfo(logger, "Debt position created successfully")
            }
            .doOnError { _ ->
                LogTracingUtils.loggerTracingUtils()
                    .dependency(LogTracingUtils.GPD_DEPENDENCY)
                    .details(
                        mapOf(
                            "organization_fiscal_code" to organizationFiscalCode,
                        ))
                    .failure()
                    .logError(logger, "Error creating debt position")
            }

    private fun badRequest(description: String) =
        RestApiException(HttpStatus.BAD_REQUEST, "Bad Request", description)
}
