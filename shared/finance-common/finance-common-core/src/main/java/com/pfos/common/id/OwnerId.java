package com.pfos.common.id;

public record OwnerId (String value){

    public static final String PX_USR = "usr";
    public static final String PX_ANONYMOUS = "anonymous";
    public static final OwnerId ANONYMOUS = new OwnerId(PX_ANONYMOUS);

    public OwnerId{
       if(value==null || (!"anonymous".equals(value)) && !PrefixedUlid.isValid("usr", value)){
            throw new IllegalArgumentException("Owner Id must be 'anonymous' or a valid usr_<ULID>");
       }
    }

    public static OwnerId of(String value){
        if(value==null){
            return null;
        }
        String trimmed = value.trim();
        return PX_ANONYMOUS.equals(trimmed) ? ANONYMOUS : new OwnerId(trimmed);
    }

    public static OwnerId generate(){
        return new OwnerId(PrefixedUlid.generate(PX_USR));
    }

    public boolean isAnonymous(){
        return this == ANONYMOUS || PX_ANONYMOUS.equals(value);
    }


}
