package it.pagopa.posgw.debtposition.handler.controllers.v1

import it.pagopa.generated.posgw.debtposition.handler.model.*
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.aot.hint.MemberCategory
import org.springframework.aot.hint.RuntimeHints
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates

class ApiModelsHintsConfigTests {

    private val hints =
        RuntimeHints().also { ApiModelsHintsConfig().registerHints(it, javaClass.classLoader) }

    private fun assertRegistered(type: Class<*>) =
        assertTrue(
            RuntimeHintsPredicates.reflection()
                .onType(type)
                .withMemberCategories(
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.ACCESS_DECLARED_FIELDS)
                .test(hints),
            "${type.name} not registered")

    @Test
    fun `registers the request and response models`() {
        listOf(
                DebtPositionRequestDto::class.java,
                DebtPositionResponseDto::class.java,
                DebtorDto::class.java,
                PaymentOptionDto::class.java,
                InstallmentDetailDto::class.java,
                TransferItemDto::class.java,
                ProblemJsonDto::class.java)
            .forEach(::assertRegistered)
    }

    // these are only named in @JsonSubTypes, so AOT does not find them from the controller
    // signature
    @Test
    fun `registers the navGenerationDetails subtypes`() {
        assertRegistered(NavWithProvidedIuvDto::class.java)
        assertRegistered(NavWithoutProvidedIuvDto::class.java)
    }

    // Kotlin reflection reads the sealed interface metadata (sealedSubclasses) to resolve subtypes
    @Test
    fun `registers the sealed navGenerationDetails interface`() {
        assertRegistered(InstallmentDetailNavGenerationDetailsDto::class.java)
    }

    @Test
    fun `registers the nested enums of the models`() {
        assertRegistered(DebtorDto.Type::class.java)
        assertRegistered(DebtPositionResponseDto.Status::class.java)
    }
}
