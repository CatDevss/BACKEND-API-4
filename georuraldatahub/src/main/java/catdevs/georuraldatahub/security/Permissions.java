package catdevs.georuraldatahub.security;

/** Regras de acesso espelhadas pela matriz em src/access/session.ts do portal. */
public final class Permissions {
    private static final String OPERATIONAL_READ = "hasAnyRole('ADMIN','GESTOR','OPERADOR','ANALISTA')";
    private static final String DATA_READ = "hasAnyRole('GESTOR','OPERADOR','ANALISTA')";

    public static final String AUDIT_READ = "hasRole('AUDITOR')";
    public static final String BUCKET_DELETE = "hasRole('GESTOR')";
    public static final String FILES_READ = OPERATIONAL_READ;
    public static final String FILES_DOWNLOAD = DATA_READ;
    public static final String FILES_PUBLISH = "hasAnyRole('GESTOR','ANALISTA')";
    public static final String SOURCES_READ = OPERATIONAL_READ;
    public static final String SOURCES_CREATE = "hasRole('GESTOR')";
    public static final String SOURCES_UPDATE = DATA_READ;
    public static final String DICTIONARIES_READ = DATA_READ;
    public static final String DICTIONARIES_MANAGE = "hasRole('GESTOR')";
    public static final String DICTIONARIES_GENERATE = "hasAnyRole('GESTOR','OPERADOR')";
    public static final String DATASETS_READ = DATA_READ;
    public static final String DATASETS_MANAGE = "hasRole('OPERADOR')";
    public static final String REPORTS_DELETE = OPERATIONAL_READ;
    public static final String MAP_READ = DATA_READ;
    public static final String INGESTION_RUN = "hasRole('OPERADOR')";
    public static final String QUARANTINE_READ = OPERATIONAL_READ;
    public static final String QUARANTINE_MANAGE = "hasRole('OPERADOR')";
    public static final String USERS_MANAGE = "hasRole('ADMIN')";
    public static final String AUTHENTICATED = "isAuthenticated()";

    private Permissions() {
    }
}
