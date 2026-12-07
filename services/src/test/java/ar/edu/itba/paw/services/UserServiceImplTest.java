package ar.edu.itba.paw.services;

import ar.edu.itba.paw.interfaces.daos.UserDao;
import ar.edu.itba.paw.interfaces.services.VerificationTokenService;
import ar.edu.itba.paw.models.User;
import ar.edu.itba.paw.models.VerificationToken;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Optional;

import static org.junit.Assert.*;

@RunWith(MockitoJUnitRunner.class)
public class UserServiceImplTest {
    private static final int USER_ID = 1;
    private static final int TOKEN_ID = 5;
    private static final String TOKEN = "the-token";

    @InjectMocks
    private final UserServiceImpl userService = new UserServiceImpl();

    @Mock
    private UserDao userDaoMock;
    @Mock
    private VerificationTokenService verificationTokenServiceMock;

    private User unverifiedUser() {
        VerificationToken token = new VerificationToken();
        token.setId(TOKEN_ID);
        token.setToken(TOKEN);

        User user = new User();
        user.setId(USER_ID);
        user.setEmail("patient@example.com");
        user.setVerified(false);
        user.setVerificationToken(token);
        return user;
    }

    @Test
    public void verifyMarksTheUserVerifiedAndDeletesTheToken() {
        User savedUser = unverifiedUser();
        Mockito.when(userDaoMock.findById(USER_ID)).thenReturn(Optional.of(savedUser));

        // The caller's copy, as the resource passes it
        assertTrue(userService.verify(unverifiedUser(), TOKEN));

        assertTrue(savedUser.getVerified());
        assertNull(savedUser.getVerificationToken());
        // The user stops pointing to the token before the token is deleted
        InOrder inOrder = Mockito.inOrder(userDaoMock, verificationTokenServiceMock);
        inOrder.verify(userDaoMock).update(savedUser);
        inOrder.verify(verificationTokenServiceMock).remove(TOKEN_ID);
    }

    @Test
    public void verifyRejectsAWrongToken() {
        User savedUser = unverifiedUser();
        Mockito.when(userDaoMock.findById(USER_ID)).thenReturn(Optional.of(savedUser));

        assertFalse(userService.verify(unverifiedUser(), "another-token"));

        assertFalse(savedUser.getVerified());
        Mockito.verify(userDaoMock, Mockito.never()).update(Mockito.any());
        Mockito.verify(verificationTokenServiceMock, Mockito.never()).remove(Mockito.anyInt());
    }

    @Test
    public void verifyDoesNothingForAVerifiedUser() {
        User savedUser = unverifiedUser();
        savedUser.setVerified(true);
        Mockito.when(userDaoMock.findById(USER_ID)).thenReturn(Optional.of(savedUser));

        assertFalse(userService.verify(unverifiedUser(), TOKEN));

        Mockito.verify(verificationTokenServiceMock, Mockito.never()).remove(Mockito.anyInt());
    }
}
