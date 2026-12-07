package ar.edu.itba.paw.services;

import ar.edu.itba.paw.interfaces.MediCareException;
import ar.edu.itba.paw.interfaces.daos.WorkdayDao;
import ar.edu.itba.paw.models.Doctor;
import ar.edu.itba.paw.models.Workday;
import ar.edu.itba.paw.models.WorkdayDay;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@RunWith(MockitoJUnitRunner.class)
public class WorkdayServiceImplTest {
    @InjectMocks
    private final WorkdayServiceImpl workdayService = new WorkdayServiceImpl();

    @Mock
    private WorkdayDao workdayDaoMock;

    private Doctor doctor;

    @Before
    public void setUp() {
        doctor = new Doctor();
        doctor.setId(1);
        // The doctor already works on Mondays from 9 to 10
        Mockito.when(workdayDaoMock.findByDoctor(doctor))
                .thenReturn(Collections.singletonList(workday(WorkdayDay.MONDAY, 9, 0, 10, 0)));
    }

    private Workday workday(WorkdayDay day, int startHour, int startMinute, int endHour, int endMinute) {
        Workday workday = new Workday();
        workday.setDoctor(doctor);
        workday.setDay(day);
        workday.setStartHour(startHour);
        workday.setStartMinute(startMinute);
        workday.setEndHour(endHour);
        workday.setEndMinute(endMinute);
        return workday;
    }

    private void create(Workday... workdays) {
        workdayService.create(Arrays.asList(workdays));
    }

    @Test(expected = MediCareException.class)
    public void theSameRangeOverlaps() {
        create(workday(WorkdayDay.MONDAY, 9, 0, 10, 0));
    }

    @Test(expected = MediCareException.class)
    public void aContainingRangeOverlaps() {
        create(workday(WorkdayDay.MONDAY, 8, 0, 11, 0));
    }

    @Test(expected = MediCareException.class)
    public void aContainedRangeOverlaps() {
        create(workday(WorkdayDay.MONDAY, 9, 15, 9, 45));
    }

    @Test(expected = MediCareException.class)
    public void aRangeStartingInsideOverlaps() {
        create(workday(WorkdayDay.MONDAY, 9, 30, 11, 0));
    }

    @Test(expected = MediCareException.class)
    public void rangesInTheSameRequestOverlap() {
        create(workday(WorkdayDay.TUESDAY, 9, 0, 10, 0), workday(WorkdayDay.TUESDAY, 9, 30, 10, 30));
    }

    @Test
    public void touchingRangesAndOtherDaysDont() {
        List<Workday> workdays = Arrays.asList(
                workday(WorkdayDay.MONDAY, 10, 0, 11, 0),
                workday(WorkdayDay.MONDAY, 8, 0, 9, 0),
                workday(WorkdayDay.TUESDAY, 9, 0, 10, 0)
        );
        Mockito.when(workdayDaoMock.create(workdays)).thenReturn(workdays);

        Collection<Workday> created = workdayService.create(workdays);

        Mockito.verify(workdayDaoMock).create(workdays);
        org.junit.Assert.assertEquals(workdays, created);
    }
}
