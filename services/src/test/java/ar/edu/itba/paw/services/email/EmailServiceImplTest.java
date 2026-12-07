package ar.edu.itba.paw.services.email;

import ar.edu.itba.paw.interfaces.daos.AppointmentDao;
import ar.edu.itba.paw.models.*;
import org.joda.time.LocalDateTime;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import java.util.Optional;

import static org.junit.Assert.*;

/**
 * The reminder runs a day before the appointment, from a task scheduled up to two days before it.
 */
@RunWith(MockitoJUnitRunner.class)
public class EmailServiceImplTest {
    private static final int APPOINTMENT_ID = 3;

    @InjectMocks
    private final EmailServiceImpl emailService = new EmailServiceImpl();

    @Mock
    private AppointmentDao appointmentDaoMock;
    @Mock
    private JavaMailSender javaMailSenderMock;

    @Before
    public void setUp() {
        ReflectionTestUtils.setField(emailService, "emailUser", "medicare@example.com");
    }

    private Appointment appointment(AppointmentStatus status, String doctorEmail) {
        User patientUser = new User();
        patientUser.setId(1);
        patientUser.setEmail("patient@example.com");
        Patient patient = new Patient();
        patient.setId(1);
        patient.setUser(patientUser);

        Doctor doctor = new Doctor();
        doctor.setId(2);
        doctor.setEmail(doctorEmail);

        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT_ID);
        appointment.setFromDate(LocalDateTime.now().plusDays(1));
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setAppointmentStatus(status);
        return appointment;
    }

    private void sendReminder() {
        emailService.sendReminder(APPOINTMENT_ID, "Doctor reminder", "<p>doctor</p>", "Patient reminder", "<p>patient</p>");
    }

    @Test
    public void aCancelledAppointmentGetsNoReminderAndStaysCancelled() {
        Mockito.when(appointmentDaoMock.findById(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment(AppointmentStatus.CANCELLED, "doctor@example.com")));

        sendReminder();

        Mockito.verify(javaMailSenderMock, Mockito.never()).send(Mockito.any(MimeMessage.class));
        Mockito.verify(appointmentDaoMock, Mockito.never()).update(Mockito.any());
    }

    @Test
    public void aPendingAppointmentIsRemindedOnce() {
        Mockito.when(appointmentDaoMock.findById(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment(AppointmentStatus.PENDING, "doctor@example.com")));
        Mockito.when(javaMailSenderMock.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));

        sendReminder();

        Mockito.verify(javaMailSenderMock, Mockito.times(2)).send(Mockito.any(MimeMessage.class));
        ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
        Mockito.verify(appointmentDaoMock).update(saved.capture());
        assertTrue(saved.getValue().wasNotificationEmailSent());
        assertEquals(AppointmentStatus.PENDING, saved.getValue().getAppointmentStatus());
    }

    @Test
    public void aDoctorWithoutEmailDoesntStopThePatientsReminder() {
        Mockito.when(appointmentDaoMock.findById(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment(AppointmentStatus.PENDING, null)));
        Mockito.when(javaMailSenderMock.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));

        sendReminder();

        Mockito.verify(javaMailSenderMock, Mockito.times(1)).send(Mockito.any(MimeMessage.class));
        Mockito.verify(appointmentDaoMock).update(Mockito.any());
    }

    @Test
    public void anAlreadyRemindedAppointmentIsntRemindedAgain() {
        Appointment appointment = appointment(AppointmentStatus.PENDING, "doctor@example.com");
        appointment.setWasNotificationEmailSent(true);
        Mockito.when(appointmentDaoMock.findById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));

        sendReminder();

        Mockito.verify(javaMailSenderMock, Mockito.never()).send(Mockito.any(MimeMessage.class));
    }
}
