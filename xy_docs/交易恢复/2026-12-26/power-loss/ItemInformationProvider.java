package org.gms.server;
public class ItemInformationProvider { public static ItemInformationProvider getInstance() {return new ItemInformationProvider();} public boolean isAccountRestricted(int id){return false;} public int getEquipLevel(int id, boolean max) {return 1;} }
