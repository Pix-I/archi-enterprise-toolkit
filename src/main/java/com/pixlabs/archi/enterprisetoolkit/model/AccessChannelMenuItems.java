package com.pixlabs.archi.enterprisetoolkit.model;

/**
 * The items of the Set access channel submenu: one per value in access-channel.json (each
 * value all the selected elements have marked), Several... (a comma-separated list), then Clear.
 */
public class AccessChannelMenuItems extends StatusMenuItems {

    static final String COMMAND = "com.pixlabs.archi.enterprisetoolkit.setAccessChannel";

    @Override
    protected StatusProperty property() {
        return StatusProperty.accessChannel();
    }

    @Override
    protected String command() {
        return COMMAND;
    }

    @Override
    protected String valueParameter() {
        return SetAccessChannelHandler.VALUE_PARAMETER;
    }

    @Override
    protected String severalParameter() {
        return SetAccessChannelHandler.SEVERAL_PARAMETER;
    }
}
