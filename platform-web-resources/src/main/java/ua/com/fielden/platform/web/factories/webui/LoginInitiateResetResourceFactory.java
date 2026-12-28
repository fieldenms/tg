package ua.com.fielden.platform.web.factories.webui;

import static org.restlet.data.Method.GET;
import static org.restlet.data.Method.POST;
import static ua.com.fielden.platform.web.factories.webui.ResourceFactoryUtils.rejectIfPathIsLonger;

import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;

import com.google.inject.Injector;

import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.filters.CsrfProtectionFilter;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource;
import ua.com.fielden.platform.web.resources.webui.PasswordResetInitiator;

/**
 * A factory for a web resource that initiates the password recovery procedure.
 *
 * @author TG Team
 *
 */
public class LoginInitiateResetResourceFactory extends Restlet {
    
    private final Injector injector;
    
    public LoginInitiateResetResourceFactory(final Injector injector) {
        this.injector = injector;
    }
    
    @Override
    public void handle(final Request request, final Response response) {
        super.handle(request, response);
        // This resource is attached outside of CsrfProtectionFilter, and a forged request would let another site initiate a password reset for any user.
        if (CsrfProtectionFilter.rejectIfForged(request, response)) {
            return;
        }
        if (rejectIfPathIsLonger(request, response)) {
            return;
        }
        if (GET.equals(request.getMethod()) || POST.equals(request.getMethod())) {
            new LoginInitiateResetResource(
                    injector.getInstance(IWebResourceLoader.class),
                    injector.getInstance(PasswordResetInitiator.class),
                    injector.getInstance(IDeviceProvider.class),
                    injector.getInstance(IDates.class),
                    getContext(),
                    request,
                    response
            ).handle();
        }
    }
    
}