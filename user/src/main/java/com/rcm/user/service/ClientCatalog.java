package com.rcm.user.service;

import com.rcm.user.model.ClientDirectory;

/** Source of the clients users can be granted. RCM Charge owns the client list. */
@FunctionalInterface
public interface ClientCatalog {

	ClientDirectory directory();
}
