package pu.fmi.modelrent.homework.hw2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.external.BillingService;
import pu.fmi.modelrent.external.NotificationService;
import pu.fmi.modelrent.external.PaymentDeclinedException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;
import pu.fmi.modelrent.service.JobService;
import pu.fmi.modelrent.service.PriceCalculator;

@ExtendWith(MockitoExtension.class)
class JobServiceTicketsTest {

  private static final String SMALL_MODEL = "maritsa-small-1";

  @Mock private BillingService billingService;
  @Mock private NotificationService notificationService;

  private JobService jobService;

  @BeforeEach
  void setUp() {
    jobService =
        new JobService(
            new ModelRepository(), new PriceCalculator(), notificationService, billingService);
  }

  private Job startedJob(Client client, long tokens) {
    Job job = jobService.submitJob(client, SMALL_MODEL, tokens);
    jobService.startJob(job.getId());
    return job;
  }

  // 1а. 5 от 50 опита паднаха с ModelRentException "Payment declined"; успешен опит отнема около 3,5 s.
  // Тестът е бавен, защото истинските BillingService и NotificationService симулират мрежата с
  // Thread.sleep (1,5 s за банката + 2 s за имейла). Понякога пада, защото истинската банка
  // отказва случайно около 1 от 10 плащания (Random), така че резултатът зависи от късмета.
  @Test
  @DisplayName("Приключването освобождава модела, добавя токените, таксува и праща съобщение")
  void completeJobChargesClientAddsTokensAndNotifies() {
    Client ana = new Client("Ана", Role.STUDENT);
    Job job = startedJob(ana, 10_000);

    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(ana.getUsedTokensThisMonth()).isEqualTo(10_000);
    assertThat(job.getPrice()).isEqualByComparingTo("0.50");
    verify(billingService, times(1)).charge(ana, job.getPrice());
    verify(notificationService, times(1)).send(ana, "Job #1 completed");
  }

  // Тикет #101: НЕОСНОВАТЕЛНО - задачата наистина остава RUNNING и моделът е зает, но токените на Ана не са добавени (addUsedTokens изобщо не е извикан), т.е. страхът ѝ е неоснователен.
  @Test
  @DisplayName("Тикет #101: отказана карта - задачата остава RUNNING, токени не се добавят")
  void ticket101DeclinedPaymentLeavesJobRunningAndAddsNoTokens() {
    Client ana = spy(new Client("Ана", Role.STUDENT));
    Job job = startedJob(ana, 10_000);
    doThrow(new PaymentDeclinedException("Card declined"))
        .when(billingService)
        .charge(ana, job.getPrice());

    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
        .isExactlyInstanceOf(ModelRentException.class)
        .hasMessage("Payment declined");

    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();
    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);
  }

  // Тикет #102: НЕОСНОВАТЕЛНО - задачата от 1 токен наистина струва 0.00, но charge изобщо не е извикан, т.е. опит за плащане няма.
  @Test
  @DisplayName("Тикет #102: задача с цена 0.00 не се таксува")
  void ticket102FreeJobIsNotCharged() {
    Client maria = new Client("Мария", Role.PHD);
    Job job = startedJob(maria, 1);
    assertThat(job.getPrice()).isEqualByComparingTo("0.00");

    jobService.completeJob(job.getId());

    verify(billingService, never()).charge(maria, job.getPrice());
    verify(billingService, never()).charge(any(), any());
    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    verify(notificationService, times(1)).send(maria, "Job #1 completed");
  }

  // Тикет #103: НЕОСНОВАТЕЛНО - имейлът наистина не е тръгнал, но задачата е приключена (COMPLETED, моделът е свободен, токените са добавени), затова таксуването с цената ѝ е правилно.
  @Test
  @DisplayName("Тикет #103: паднал имейл сървър не спира приключването")
  void ticket103FailedEmailStillCompletesJob() {
    Client georgi = new Client("Георги", Role.PARTNER);
    Job job = startedJob(georgi, 10_000);
    doThrow(new RuntimeException("SMTP server is down"))
        .when(notificationService)
        .send(georgi, "Job #1 completed");

    assertThatCode(() -> jobService.completeJob(job.getId())).doesNotThrowAnyException();

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(georgi.getUsedTokensThisMonth()).isEqualTo(10_000);
    assertThat(job.getPrice()).isEqualByComparingTo("1.00");
    verify(billingService, times(1)).charge(georgi, job.getPrice());
    verify(notificationService, times(1)).send(georgi, "Job #1 completed");
  }

  // Тикет #104: НЕОСНОВАТЕЛНО - charge е извикан два пъти, но първият опит е отказан от банката, така че парите са взети веднъж, а токените са добавени и имейлът е изпратен само веднъж.
  @Test
  @DisplayName("Тикет #104: отказ, после успех - едно плащане, токените се броят веднъж")
  void ticket104RetryAfterDeclineChargesAndCountsTokensOnce() {
    Client ana = spy(new Client("Ана", Role.STUDENT));
    Job job = startedJob(ana, 10_000);
    doThrow(new PaymentDeclinedException("Card declined"))
        .doNothing()
        .when(billingService)
        .charge(ana, job.getPrice());

    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
        .isExactlyInstanceOf(ModelRentException.class)
        .hasMessage("Payment declined");

    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();
    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);

    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(ana.getUsedTokensThisMonth()).isEqualTo(10_000);
    verify(billingService, times(2)).charge(ana, job.getPrice());
    verify(ana, times(1)).addUsedTokens(10_000);
    verify(notificationService, times(1)).send(ana, "Job #1 completed");

    InOrder inOrder = inOrder(billingService, ana, notificationService);
    inOrder.verify(billingService, times(2)).charge(ana, job.getPrice());
    inOrder.verify(ana).addUsedTokens(10_000);
    inOrder.verify(notificationService).send(ana, "Job #1 completed");
  }

  // Тикет #105: ОСНОВАТЕЛНО - задачата наистина е безплатна (0.00), но изразходваните токени на Мария наистина са се увеличили с 1, защото квотата се брои в токени, а не в пари.
  @Test
  @DisplayName("Тикет #105: безплатна задача пак се брои към квотата")
  void ticket105FreeJobStillCountsTowardsQuota() {
    Client maria = new Client("Мария", Role.PHD);
    Job job = startedJob(maria, 1);
    assertThat(job.getPrice()).isEqualByComparingTo("0.00");
    assertThat(maria.getUsedTokensThisMonth()).isZero();

    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(maria.getUsedTokensThisMonth()).isEqualTo(1);
    verifyNoInteractions(billingService);
  }
}
