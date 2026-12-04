package it.pagopa.posgw.debtposition.handler

import it.pagopa.generated.posgw.gpd.model.DebtorModelDto
import it.pagopa.generated.posgw.gpd.model.InstallmentModelDto
import it.pagopa.generated.posgw.gpd.model.PaymentOptionModelV3Dto
import it.pagopa.generated.posgw.gpd.model.PaymentPositionModelV3Dto
import java.time.LocalDateTime

fun gpdPosition(iupd: String = "test-iupd", status: PaymentPositionModelV3Dto.Status? = null) =
    PaymentPositionModelV3Dto(
        iupd = iupd,
        companyName = "test-company",
        paymentOption =
            listOf(
                PaymentOptionModelV3Dto(
                    debtor =
                        DebtorModelDto(
                            type = DebtorModelDto.Type.F,
                            fiscalCode = "ROSMRI87A04H501K",
                            fullName = "Mario Rossi"),
                    installments =
                        listOf(
                            InstallmentModelDto(
                                iuv = "02000100000012345",
                                amount = 1000L,
                                description = "test",
                                dueDate = LocalDateTime.now())))),
        status = status)
