package ar.edu.itba.paw.services;

import ar.edu.itba.paw.interfaces.MediCareException;
import ar.edu.itba.paw.interfaces.daos.WorkdayDao;
import ar.edu.itba.paw.interfaces.services.DoctorService;
import ar.edu.itba.paw.interfaces.services.WorkdayService;
import ar.edu.itba.paw.models.*;
import ar.edu.itba.paw.services.generics.GenericServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;

@Service
public class WorkdayServiceImpl extends GenericServiceImpl<WorkdayDao, Workday, Integer> implements WorkdayService {
    @Autowired
    private WorkdayDao repository;
    @Autowired
    private DoctorService doctorService;

    @Override
    public List<Workday> findByUser(User user) {
        return this.repository.findByUser(user);
    }

    @Override
    public List<Workday> findByDoctor(Doctor doctor) {
        return this.repository.findByDoctor(doctor);
    }

    @Override
    public List<Workday> findByDoctor(Doctor doctor, WorkdayDay day) {
        return this.repository.findByDoctor(doctor, day);
    }

    @Override
    public boolean doctorWorks(Doctor doctor, AppointmentTimeSlot timeSlot) {
        return this.repository.doctorWorks(doctor, timeSlot);
    }

    @Transactional
    @Override
    public Collection<Workday> create(Collection<Workday> workdays) {
        if(workdays.isEmpty()){
            return Collections.emptyList();
        }
        Doctor doctor = workdays.stream().findAny().get().getDoctor();
        // Compare each new workday with the saved ones and with the others in the same request
        List<Workday> workdayList = new LinkedList<>(findByDoctor(doctor));
        for (Workday newWorkday : workdays) {
            for (Workday workday : workdayList) {
                if (overlap(workday, newWorkday)) {
                    throw new MediCareException("Workday date overlaps with an existing one");
                }
            }
            workdayList.add(newWorkday);
        }
        return this.repository.create(workdays);
    }

    @Override
    public void remove(Integer id, User user) {
        List<Doctor> doctors = this.doctorService.findByUser(user);
        Optional<Workday> workdayOptional = findById(id);
        if (!workdayOptional.isPresent())
            throw new IllegalArgumentException();
        if(!doctors.contains(workdayOptional.get().getDoctor()))
            throw new MediCareException("The user is not allowed to delete this workday");
        this.repository.remove(workdayOptional.get());
    }

    static boolean overlap(Workday a, Workday b) {
        // Two ranges overlap when each one starts before the other ends; touching ranges (9-10 and 10-11) don't
        return a.getDay().equals(b.getDay())
                && a.getStartTime().isBefore(b.getEndTime())
                && b.getStartTime().isBefore(a.getEndTime());
    }

    @Override
    protected WorkdayDao getRepository() {
        return this.repository;
    }
}
