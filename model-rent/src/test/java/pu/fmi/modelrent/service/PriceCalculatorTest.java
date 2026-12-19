package pu.fmi.modelrent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.model.AiModel;
import pu.fmi.modelrent.model.enums.ModelSize;
import pu.fmi.modelrent.model.enums.Role;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

public class PriceCalculatorTest {

    private AiModel model;
    private PriceCalculator priceCalculator;

    @BeforeEach
    void setUp(){
        model = new AiModel(
                "trakia-medium-1",
                    ModelSize.MEDIUM,
                    new BigDecimal("0.40")
        );

        priceCalculator = new PriceCalculator();
    }

    @Test
    void testThatPartnerHaveNoDiscount(){
        BigDecimal calculatedPrice =
                priceCalculator.calculate(
                        model,
                        10_000,
                        Role.PARTNER
                );

        assertEquals(4.00, calculatedPrice.doubleValue());
    }

    @Test
    void testThatStudentsHaveDiscount(){
        BigDecimal calculatedPrice =
                priceCalculator.calculate(
                        model,
                        10_000,
                        Role.STUDENT
                );

        BigDecimal expectedPrice = new BigDecimal("2.00");

        assertEquals(0, expectedPrice.compareTo(calculatedPrice));
    }

    @Test
    void testThatTeacherHaveDiscount(){
        BigDecimal calculatedPrice =
                priceCalculator.calculate(
                        model,
                        10_000,
                        Role.TEACHER
                );

        BigDecimal expectedPrice = new BigDecimal("3.20");

        assertEquals(0, expectedPrice.compareTo(calculatedPrice));
    }

    @Test
    void testThatPhdHaveDiscount(){
        BigDecimal calculatedPrice =
                priceCalculator.calculate(
                        model,
                        10_000,
                        Role.PHD
                );

        BigDecimal expectedPrice = new BigDecimal("2.80");

        assertEquals(0, expectedPrice.compareTo(calculatedPrice));
    }

    @Test
    @DisplayName("Тестваме, че хвърля грешка, ако модела е null")
    void testThatAiModelIsRequired(){

        ModelRentException exception = assertThrows(ModelRentException.class,
                () -> priceCalculator.calculate(
                null,
                10_000,
                Role.PHD)
        );

        assertEquals("Model is required", exception.getMessage());
    }

    @Test
    @DisplayName("Хвърля грешка, ако ролята на клиента е null")
    void testThatRoleIsRequired(){

        ModelRentException exception = assertThrowsExactly(ModelRentException.class,
                () -> priceCalculator.calculate(
                        model,
                        10_000,
                        null)
        );

        assertEquals("Role is required", exception.getMessage());
    }

    @ParameterizedTest(name = "{0} с {1} токена -> {2}")
    @DisplayName("Цена за trakia-medium-1 според ролята и броя токени")
    @CsvSource({
            "STUDENT, 2000000, 360.00",
            "PARTNER, 1000000, 400.00",
            "PARTNER, 1000001, 360.00",
            "PHD,     50000,   14.00",
            "TEACHER, 123456,  39.51",
            "TEACHER, 2000000, 576.00"
    })
    void testPriceForDifferentRolesAndTokens(Role role, long tokens, BigDecimal expectedPrice){
        BigDecimal calculatedPrice =
                priceCalculator.calculate(
                        model,
                        tokens,
                        role
                );

        assertEquals(0, expectedPrice.compareTo(calculatedPrice));
    }
}
