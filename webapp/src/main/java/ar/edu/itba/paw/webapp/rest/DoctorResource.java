package ar.edu.itba.paw.webapp.rest;

import ar.edu.itba.paw.interfaces.services.DoctorService;
import ar.edu.itba.paw.interfaces.services.DoctorSpecialtyService;
import ar.edu.itba.paw.interfaces.services.LocalityService;
import ar.edu.itba.paw.models.Doctor;
import ar.edu.itba.paw.models.DoctorSpecialty;
import ar.edu.itba.paw.models.Locality;
import ar.edu.itba.paw.models.Paginator;
import ar.edu.itba.paw.models.User;
import ar.edu.itba.paw.webapp.media_types.DoctorMIME;
import ar.edu.itba.paw.webapp.media_types.ErrorMIME;
import ar.edu.itba.paw.webapp.media_types.MIMEHelper;
import ar.edu.itba.paw.webapp.models.error.ErrorConstants;
import ar.edu.itba.paw.webapp.rest.utils.GenericResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.*;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.core.UriInfo;
import java.util.*;
import java.util.stream.Collectors;

@Path("/doctors")
@Component
public class DoctorResource extends GenericResource {
    @Autowired
    private DoctorSpecialtyService doctorSpecialtyService;
    @Autowired
    private DoctorService doctorService;
    @Autowired
    private LocalityService localityService;

    @GET
    @Produces({DoctorMIME.GET_LIST, ErrorMIME.ERROR})
    public Response getCollection(
            @Context HttpHeaders httpheaders,
            @Context UriInfo uriInfo,
            @QueryParam("page") Integer page,
            @QueryParam("per_page") Integer perPage,
            @QueryParam("locality") Integer locality,
            @QueryParam("specialty") Integer specialty,
            @QueryParam("name") String name) {
        MIMEHelper.assertServerType(httpheaders, DoctorMIME.GET_LIST);

        if (page == null) {
            throw this.unprocessableEntity(ErrorConstants.DOCTOR_PAGINATION_MISSING_PAGE);
        } else if (page < 1) {
            throw this.unprocessableEntity(ErrorConstants.DOCTOR_PAGINATION_INVALID_PAGE);
        }

        if (perPage == null) {
            perPage = DoctorResource.DEFAULT_PER_PAGE;
        } else if (perPage < DoctorResource.MIN_PER_PAGE || perPage > DoctorResource.MAX_PER_PAGE) {
            throw this.unprocessableEntity(ErrorConstants.DOCTOR_PAGINATION_INVALID_PER_PAGE);
        }

        Collection<Locality> searchedLocalities;
        if (locality == null) {
            searchedLocalities = Collections.emptyList();
        } else {
            Optional<Locality> searchedLocality = this.localityService.findById(locality);
            if (!searchedLocality.isPresent()) {
                // An unknown locality matches no doctor (an empty filter would match all of them)
                return this.emptyPage(page, perPage, uriInfo);
            }
            searchedLocalities = Collections.singletonList(searchedLocality.get());
        }

        Collection<DoctorSpecialty> searchedSpecialties;
        if (specialty == null) {
            searchedSpecialties = Collections.emptyList();
        } else {
            Optional<DoctorSpecialty> searchedSpecialty = this.doctorSpecialtyService.findById(specialty);
            if (!searchedSpecialty.isPresent()) {
                return this.emptyPage(page, perPage, uriInfo);
            }
            searchedSpecialties = Collections.singletonList(searchedSpecialty.get());
        }

        if (name != null) name = name.trim();

        Paginator<Doctor> paginationResponse;
        if (name != null && !name.isEmpty()) {
            Set<String> words = new HashSet<>(Arrays.asList(name.split(" ")));
            paginationResponse = this.doctorService.findBy(
                    words,
                    words,
                    null,
                    searchedSpecialties,
                    searchedLocalities,
                    page,
                    perPage
            );
        } else {
            paginationResponse = this.doctorService.findBy(
                    (String) null,
                    null,
                    null,
                    searchedSpecialties,
                    searchedLocalities,
                    page,
                    perPage
            );
        }

        return this.createPaginatorResponse(paginationResponse, uriInfo)
                .type(DoctorMIME.GET_LIST)
                .build();
    }

    private Response emptyPage(int page, int perPage, UriInfo uriInfo) {
        return this.createPaginatorResponse(new Paginator<Doctor>(Collections.emptyList(), page, perPage, 0L), uriInfo)
                .type(DoctorMIME.GET_LIST)
                .build();
    }

    @GET
    @Path("{id}")
    @Produces({DoctorMIME.GET, ErrorMIME.ERROR})
    public Response getEntity(
            @Context HttpHeaders httpheaders,
            @PathParam("id") Integer id) {
        MIMEHelper.assertServerType(httpheaders, DoctorMIME.GET);

        if (id == null) throw this.missingPathParams();

        Optional<Doctor> doctorOptional = this.doctorService.findById(id);
        if (!doctorOptional.isPresent()) throw this.notFound();

        return Response.ok(doctorOptional.get()).type(DoctorMIME.GET).build();
    }

    @PUT
    @Path("{id}")
    @Produces({DoctorMIME.GET, ErrorMIME.ERROR})
    @Consumes(DoctorMIME.UPDATE)
    public Response updateEntity(
            Doctor doctor,
            @Context HttpHeaders httpheaders,
            @Context HttpServletRequest request,
            @PathParam("id") Integer id) {
        MIMEHelper.assertServerType(httpheaders, DoctorMIME.GET);

        if (!this.isDoctor()) throw this.forbidden();
        if (id == null) throw this.missingPathParams();
        if (doctor == null) throw this.missingBodyParams();

        Optional<Doctor> doctorOptional = this.doctorService.findById(id);
        if (!doctorOptional.isPresent()) throw this.notFound();

        // A doctor can only edit their own profile
        User user = this.assertUserUnauthorized(request);
        if (!doctorOptional.get().getUser().getId().equals(user.getId())) throw this.forbidden();

        if (doctor.getDoctorSpecialties() == null) {
            // specialtyIds left out: keep the current ones
            doctor.setDoctorSpecialties(doctorOptional.get().getDoctorSpecialties());
        }
        Collection<DoctorSpecialty> doctorSpecialties = this.doctorSpecialtyService.findByIds(
                doctor.getDoctorSpecialties()
                        .stream()
                        .map(DoctorSpecialty::getId)
                        .collect(Collectors.toList())
        );
        if (doctorSpecialties.size() != doctor.getDoctorSpecialties().size()) {
            throw this.unprocessableEntity(ErrorConstants.DOCTOR_UPDATE_SOME_INVALID_SPECIALTIES);
        }

        Doctor savedDoctor = doctorOptional.get();
        savedDoctor.setEmail(doctor.getEmail());
        savedDoctor.setPhone(doctor.getPhone());
        savedDoctor.setDoctorSpecialties(doctorSpecialties);

        this.doctorService.update(savedDoctor);

        return Response.status(Status.OK).entity(doctorOptional.get()).type(DoctorMIME.GET).build();
    }
}
