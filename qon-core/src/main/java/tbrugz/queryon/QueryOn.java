package tbrugz.queryon;

import java.beans.IntrospectionException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Properties;
import java.util.Set;

import javax.naming.NamingException;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.shiro.subject.Subject;

import tbrugz.queryon.action.QOnManage;
import tbrugz.queryon.exception.ForbiddenException;
import tbrugz.queryon.exception.InternalServerException;
import tbrugz.queryon.exception.NotFoundException;
import tbrugz.queryon.model.QonQuery;
import tbrugz.queryon.model.QonRelation;
import tbrugz.queryon.model.QonTable;
import tbrugz.queryon.processor.UpdatePluginUtils;
import tbrugz.queryon.resultset.ResultSetFilterDecorator;
import tbrugz.queryon.resultset.ResultSetGrantsFilterDecorator;
import tbrugz.queryon.resultset.ResultSetLimitOffsetDecorator;
import tbrugz.queryon.resultset.ResultSetMetadata2RsAdapter;
import tbrugz.queryon.resultset.ResultSetPermissionFilterDecorator;
import tbrugz.queryon.resultset.UnionResultSet;
import tbrugz.queryon.sqlcmd.ShowColumns;
import tbrugz.queryon.sqlcmd.ShowExportedKeys;
import tbrugz.queryon.sqlcmd.ShowImportedKeys;
import tbrugz.queryon.sqlcmd.ShowMetadata;
import tbrugz.queryon.sqlcmd.ShowSchemas;
import tbrugz.queryon.sqlcmd.ShowTables;
import tbrugz.queryon.syntaxes.WebSyntax;
import tbrugz.queryon.util.DBObjectUtils;
import tbrugz.queryon.util.DBUtil;
import tbrugz.queryon.util.DumpSyntaxUtils;
import tbrugz.queryon.util.MiscUtils;
import tbrugz.queryon.util.QOnContextUtils;
import tbrugz.queryon.util.QOnModelUtils;
import tbrugz.queryon.util.SchemaModelUtils;
import tbrugz.queryon.util.ShiroUtils;
import tbrugz.queryon.util.WebUtils;
import tbrugz.sqldump.JAXBSchemaXMLSerializer;
import tbrugz.sqldump.resultset.ResultSetListAdapter;
import tbrugz.sqldump.resultset.pivot.PivotResultSet;
import tbrugz.sqldump.EmptyModelGrabber;
import tbrugz.sqldump.datadump.DataDumpUtils;
import tbrugz.sqldump.datadump.DumpSyntaxBuilder;
import tbrugz.sqldump.datadump.DumpSyntaxInt;
import tbrugz.sqldump.datadump.DumpSyntaxRegistry;
import tbrugz.sqldump.datadump.RDFAbstractSyntax;
import tbrugz.sqldump.dbmd.DBMSFeatures;
import tbrugz.sqldump.dbmodel.Constraint;
import tbrugz.sqldump.dbmodel.DBIdentifiable;
import tbrugz.sqldump.dbmodel.DBObjectType;
import tbrugz.sqldump.dbmodel.ExecutableObject;
import tbrugz.sqldump.dbmodel.ExecutableParameter;
import tbrugz.sqldump.dbmodel.FK;
import tbrugz.sqldump.dbmodel.Grant;
import tbrugz.sqldump.dbmodel.ModelUtils;
import tbrugz.sqldump.dbmodel.NamedDBObject;
import tbrugz.sqldump.dbmodel.ParametrizedDBObject;
import tbrugz.sqldump.dbmodel.PrivilegeType;
import tbrugz.sqldump.dbmodel.Query;
import tbrugz.sqldump.dbmodel.Relation;
import tbrugz.sqldump.dbmodel.SchemaModel;
import tbrugz.sqldump.dbmodel.Table;
import tbrugz.sqldump.dbmodel.View;
import tbrugz.sqldump.def.DBMSResources;
import tbrugz.sqldump.def.SchemaModelGrabber;
import tbrugz.sqldump.util.ConnectionUtil;
import tbrugz.sqldump.util.IOUtil;
import tbrugz.sqldump.util.MathUtil;
import tbrugz.sqldump.util.ParametrizedProperties;
import tbrugz.sqldump.util.SQLUtils;
import tbrugz.sqldump.util.StringDecorator;
import tbrugz.sqldump.util.StringUtils;
import tbrugz.sqldump.util.Utils;

/**
 * see: Web API Design - http://info.apigee.com/Portals/62317/docs/web%20api.pdf
 */
/*
 * TODO r2rml: option to understand URLs like: Department/name=accounting;city=Cambridge
 */
@MultipartConfig
public class QueryOn extends AbstractHttpServlet {
	
	private static final long serialVersionUID = 1L;

	public enum ActionType {
		SELECT,  //done
		INSERT,
		//UPSERT? which http-method is suitable? POST?
		UPDATE,
		DELETE,
		EXECUTE, //~TODOne: execute action!
		//QUERY,   //TODOne: SQLQueries action!
		STATUS,   //~TODOne: or CONFIG? show model, user, vars...
		//XXXxx: FINDBYKEY action? return only the first result
		SQL_ANY, // any SQL (select, insert, ...)
		SELECT_ANY, // any query (select ...)
		VALIDATE_ANY,
		EXPLAIN_ANY,
		MANAGE,
		PLUGIN_ACTION,
		BEAN_QUERY,     // no side-effects
		// BEAN_ACTION, // with side-effects
		// not actions but special (global) permissions:
		INSERT_ANY,
		UPDATE_ANY,
		DELETE_ANY,
		;
		
		public String objectType() {
			switch(this) {
				case BEAN_QUERY:
					return "BEAN";
				case PLUGIN_ACTION:
					return "PLUGIN";
				default:
					return name();
			}
		}

		public String slug() {
			switch(this) {
				case SELECT_ANY:
					return "QueryAny"; //ACTION_QUERY_ANY = "QueryAny";
				case VALIDATE_ANY:
					return "ValidateAny";
				case EXPLAIN_ANY:
					return "ExplainAny";
				case SQL_ANY:
					return "SqlAny";
				case MANAGE:
					return name().toLowerCase();
				case PLUGIN_ACTION:
					return "PluginAction";
				case BEAN_QUERY:
					return "BeanQuery";
				default:
					return name();
			}
		}

		public boolean isModelRequired() {
			return !this.equals(MANAGE);
		}

		public boolean isSpecificAuthEnabled() {
			switch(this) {
				case MANAGE:
					return true;
				case PLUGIN_ACTION:
					return true;
				default:
					return false;
			}
		}

		public boolean isMethodAllowed(String httpMethod) {
			switch(this) {
				case SELECT_ANY:
				case VALIDATE_ANY:
				case EXPLAIN_ANY:
				case SQL_ANY:
					return METHOD_POST.equals(httpMethod);
				default:
					return true;
			}
		}
	}
	
	// 'status objects' (SO)
	/*public static final DBObjectType[] STATUS_OBJECTS = {
		DBObjectType.TABLE, DBObjectType.VIEW, DBObjectType.RELATION, DBObjectType.EXECUTABLE, DBObjectType.FK
	};*/

	public static final String[] DEFAULT_CLASSLOADING_PACKAGES = { "tbrugz.queryon", "tbrugz.queryon.processor", "tbrugz.sqldump", "tbrugz.sqldump.datadump", "tbrugz.sqldump.processors", "tbrugz", "" };
	
	/*public static final String ACTION_QUERY_ANY = "QueryAny";
	public static final String ACTION_VALIDATE_ANY = "ValidateAny";
	public static final String ACTION_EXPLAIN_ANY = "ExplainAny";
	public static final String ACTION_SQL_ANY = "SqlAny";*/
	
	public static final String MIME_TEXT = "text/plain";
	
	/*public enum StatusObject {
		TABLE,
		VIEW,
		EXECUTABLE,
		FK
	}*/

	public enum LimitOffsetStrategy {
		RESULTSET_CONTROL,
		SQL_LIMIT_OFFSET,
		SQL_ROWNUM,
		SQL_FETCH_FIRST //ANSI:2008? offset?
		;
		// XXX TOP ? - sqlserver... http://www.tutorialspoint.com/sql/sql-top-clause.htm / http://stackoverflow.com/questions/11226153/oracle-equivalent-rownum-for-sql-server-2005
		
		static final String PROPFILE_DBMS_SPECIFIC = "/dbms-specific-queryon.properties";
		static final ParametrizedProperties prop = new ParametrizedProperties();
		static {
			try {
				prop.load(IOUtil.getResourceAsStream(PROPFILE_DBMS_SPECIFIC));
			} catch (IOException e) {
				log.warn("LimitOffsetStrategy: "+e);
				throw new ExceptionInInitializerError(e);
			}
		}
		
		public static LimitOffsetStrategy getDefaultStrategy(String dbid) {
			String strategyStr = prop.getProperty("dbid."+dbid+".limitoffsetstretegy", RESULTSET_CONTROL.toString());
			log.debug("getLOStrategy["+dbid+"]: "+strategyStr);
			LimitOffsetStrategy strat = LimitOffsetStrategy.valueOf(strategyStr);
			return strat;
		}
		
		/*public boolean mustChangeQuery() {
			switch (this) {
			case RESULTSET_CONTROL:
				return false;
			default:
				return true;
			}
		}*/
	}
	
	public enum Protocol {
		http, https
	}
	
	private static final Log log = LogFactory.getLog(QueryOn.class);
	private static final Log logFilter = LogFactory.getLog(QueryOn.class.getName()+".filter");
	
	static final String INITP_PROPERTIES_RESOURCE = "properties-resource";
	static final String INITP_PROPERTIES_FILE = "properties-file";
	static final String SYSPROP_PROPERTIES_PATH = "queryon.properties-path";
	static final String ENV_PROPERTIES_PATH = "QON_PROPERTIES_PATH";

	//static final String INITP_MODEL_ID = "model-id";
	static final String DEFAULT_PROPERTIES_RESOURCE = "/queryon.properties";
	static final String DEFAULT_PROPERTIES_VALUES_RESOURCE = "/queryon-defaults.properties";
	static final String DEFAULT_SYNTAXES_RESOURCE = "/dumpsyntaxes-qon.properties";
	
	//static final String DEFAULT_MODELID = "default";
	
	public static final String QON_PROP_PREFIX = "queryon";
	
	static final String PROP_MODELS = "queryon.models";
	static final String PROP_MODELS_DEFAULT = "queryon.models.default";
	
	public static final String PROP_DEFAULT_LIMIT = "queryon.limit.default";
	public static final String PROP_MAX_LIMIT = "queryon.limit.max";
	static final String PROP_BASE_URL = "queryon.baseurl";
	static final String PROP_CONTEXT_PATH = "queryon.context-path";
	static final String PROP_SERVLET_PATH = "queryon.servlet-path";
	static final String PROP_HEADERS_ADDCONTENTLOCATION = "queryon.headers.addcontentlocation";
	static final String PROP_SYNTAX_DEFAULT = "queryon.syntax.default";
	static final String PROP_XTRASYNTAXES = "queryon.xtrasyntaxes";
	static final String PROP_UPDATE_PLUGINS = "queryon.update-plugins";
	static final String PROP_PROCESSORS_ON_STARTUP = "queryon.processors-on-startup";
	static final String PROP_SQLDIALECT = "queryon.sqldialect"; //TODO: sqldialect per model...
	static final String PROP_VALIDATE_GETMETADATA = "queryon.validate.x-getmetadata";
	static final String PROP_VALIDATE_ORDERCOLNAME = "queryon.validate.x-ordercolumnname";
	static final String PROP_VALIDATE_FILTERCOLNAME = "queryon.validate.x-filtercolumnname";
	public static final String PROP_SCHEMAS_TO_IGNORE = "queryon.schemas-to-ignore";
	static final String PROP_SQL_USEIDDECORATOR = "queryon.sql.use-id-decorator";
	static final String PROP_AUTH_SHIRO_ALLOW_DISABLED = "queryon.auth.shiro.allow-disabled";
	public static final String PROP_DEBUG_MODE = "queryon.debug-mode";
	static final String PROP_DISCOVERY_MODE = "queryon.discovery-mode";

	//static final String DEFAULT_XTRA_SYNTAXES = "tbrugz.queryon.syntaxes.HTMLAttrSyntax";
	static final String DEFAULT_XTRA_SYNTAXES = null;
	
	//static final String PROP_X_REQUEST_UTF8 = "queryon.x-request-utf8";

	static final String SUFFIX_GRABBERS = ".grabbers";
	static final String SUFFIX_GRABCLASS = ".grabclass";
	//static final String SUFFIX_SQLDIALECT = ".sqldialect";
	//static final String PROP_GRABCLASS = "queryon.grabclass";
	
	static final String DEFAULT_OUTPUT_SYNTAX = "html";
	
	/*
	@Deprecated
	public static final String ATTR_PROP = QOnContextUtils.ATTR_PROP;
	@Deprecated
	public static final String ATTR_MODEL_MAP = SchemaModelUtils.ATTR_MODEL_MAP;
	@Deprecated
	public static final String ATTR_DEFAULT_MODEL = SchemaModelUtils.ATTR_DEFAULT_MODEL;
	@Deprecated
	public static final String ATTR_SCHEMAS_MAP = QOnContextUtils.ATTR_SCHEMAS_MAP;
	*/
	public static final String ATTR_INIT_ERRORS = "initerrors";
	/*
	@Deprecated
	public static final String ATTR_DUMP_SYNTAX_UTILS = QOnContextUtils.ATTR_DUMP_SYNTAX_UTILS;
	@Deprecated
	public static final String ATTR_UPDATE_PLUGINS = QOnContextUtils.ATTR_UPDATE_PLUGINS;
	*/
	
	public static final String METHOD_GET = "GET";
	public static final String METHOD_HEAD = "HEAD";
	public static final String METHOD_PATCH = "PATCH";
	public static final String METHOD_POST = "POST";
	public static final String METHOD_PUT = "PUT";
	public static final String METHOD_DELETE = "DELETE";
	
	public static final String UTF8 = "UTF-8"; 

	static final String[] HEADERS_FROM_REQUEST_ATTRIBUTES = { ResponseSpec.HEADER_IS_VALID };
	
	public static final String QON_PROJECT_URL = "https://github.com/tbrugz/queryon";

	static final String EMPTY_MODEL_GRABCLASS = EmptyModelGrabber.class.getSimpleName(); //"tbrugz.sqldump.EmptyModelGrabber";
	
	protected final Properties prop = new ParametrizedProperties();
	//protected DumpSyntaxUtils dsutils;
	//SchemaModel model;
	//final Map<String, SchemaModel> models = new HashMap<String, SchemaModel>();
	
	//String propertiesResource = null;
	//String propertiesFile = null;
	
	final Map<String, List<UpdatePlugin>> updatePlugins = new HashMap<String, List<UpdatePlugin>>();
	//String modelId;
	
	boolean doFilterStatusByPermission = true; //XXX: add prop for doFilterStatusByPermission ?
	boolean doFilterStatusByQueryGrants = true; //XXX: add prop for doFilterStatusByQueryGrants ?
	static boolean validateFilterColumnNames = true;
	//boolean xSetRequestUtf8 = false;
	protected final boolean validateUpdateColumnPermissions = true; //XXX: add prop for validateUpdateColumnPermissions
	protected Integer defaultLimit = RequestSpec.DEFAULT_LIMIT;
	protected int maxLimit = RequestSpec.DEFAULT_LIMIT;

	protected boolean discoveryMode = false;
	protected boolean debugMode = false;
	private Boolean shiroEnabled = null;
	
	static final boolean preventChangesFromSelectAny = false; //XXX: add prop for preventChangesFromSelectAny
	
	public static final String doNotCheckGrantsPermission = ActionType.SELECT_ANY.name();
	
	//protected ServletContext servletContext = null;

	@Override
	public void init(ServletConfig config) throws ServletException {
		super.init(config);
		//doInitConfig(config);
		//modelId = config.getInitParameter(INITP_MODEL_ID);
		doInit(config.getServletContext());
	}
	
	static {
		//BaseResultSetCollectionAdapter.setCollectionValuesJoiner("|");
		ParametrizedProperties.setUseSystemProperties(true);
		JAXBSchemaXMLSerializer.setJaxbSchemaPackages(JAXBSchemaXMLSerializer.DEFAULT_JAXB_SCHEMA_PACKAGES+":tbrugz.queryon.model");
	}
	
	/*protected void doInitConfig(ServletConfig config) {
		//log4jInit();
		propertiesResource = config.getInitParameter(INITP_PROPERTIES_RESOURCE);
		propertiesFile = null;

		if(propertiesResource==null) {
			propertiesFile = config.getInitParameter(INITP_PROPERTIES_FILE);
			if(propertiesFile==null) {
				propertiesFile = System.getProperty(SYSPROP_PROPERTIES_PATH);
				if(propertiesFile==null) {
					propertiesFile = System.getenv(ENV_PROPERTIES_PATH);
					if(propertiesFile==null) {
						propertiesResource = DEFAULT_PROPERTIES_RESOURCE;
						log.info("queryon resource config: "+propertiesResource+" [using DEFAULT_PROPERTIES_RESOURCE]");
					}
					else {
						log.info("queryon file config: "+propertiesFile+" [using env '"+ENV_PROPERTIES_PATH+"']");
					}
				}
				else {
					log.info("queryon file config: "+propertiesFile+" [using sysprop '"+SYSPROP_PROPERTIES_PATH+"']");
				}
			}
			else {
				log.info("queryon file config: "+propertiesFile+" [using "+INITP_PROPERTIES_FILE+"]");
			}
		}
		else {
			log.info("queryon resource config: "+propertiesResource+" [using "+INITP_PROPERTIES_RESOURCE+"]");
		}
	}*/
	
	/*
	void log4jInit() {
		String log4jres = "/log4j.properties";
		InputStream is = IOUtil.getResourceAsStream(log4jres);
		if(is!=null) {
			try {
				Class<?> c = Class.forName("org.apache.log4j.PropertyConfigurator");
				Method m = c.getMethod("configure", InputStream.class);
				m.invoke(null, is);
				log.info("log4j configured with '"+log4jres+"'");
			}
			catch(ClassNotFoundException e) {
				log.warn("Log4j not found: "+e);
			}
			catch(Exception e) {
				log.warn("Error initing log4j: "+e);
			}
			//PropertyConfigurator.configure(log4jProp);
		}
		else {
			log.info("log4j not configured ['"+log4jres+"' not found]");
		}
	}
	*/
	
	/*
	 * In the absence of a char encoding qualifier (...) the default encoding of a request
	 * the container uses to create the request reader and parse POST data must be ISO-8859-1
	 * https://jakarta.ee/specifications/servlet/6.1/jakarta-servlet-spec-6.1.html#request-data-encoding
	*/
	protected void setUtf8Charset(HttpServletRequest req, HttpServletResponse resp) throws UnsupportedEncodingException {
		WebUtils.setRequestUtf8IfUnset(req);
		WebUtils.setResponseUtf8(resp);
	}
	
	protected void setContextPathInfo(ServletContext context, Protocol protocol) throws UnknownHostException {
		String contextPath = null;
		//XXX: protocol: add from ServletRequest?
		//String protocol = "http://"; //XXX https protocol??
		//XXX: path: add host port (request - ServletRequest - object needed?)? servlet mapping url-pattern?
		String path = protocol + "://" + InetAddress.getLocalHost().getHostName().toLowerCase();
		contextPath = context.getContextPath();
		String rdfBase = path +
				((!path.endsWith("/") && (!contextPath.startsWith("/"))?"/":"")) +
				contextPath;
		// scheme://domain:port/path?query_string#fragment_id - http://en.wikipedia.org/wiki/Uniform_resource_locator
		String servletPath = contextPath + WebUtils.getDefaultServletPathMapping(context, this.getClass());

		prop.setProperty(PROP_CONTEXT_PATH, contextPath);
		prop.setProperty(PROP_SERVLET_PATH, servletPath);
		prop.setProperty(RDFAbstractSyntax.PROP_RDF_BASE, rdfBase);
		log.info("path= ["+path+"] ; "+
				PROP_CONTEXT_PATH+"= ["+contextPath+"] ; "+
				PROP_SERVLET_PATH+"= ["+servletPath+"] ; "+
				RDFAbstractSyntax.PROP_RDF_BASE+"= ["+rdfBase+"]");
	}
	
	protected void doInit(ServletContext context/*, String propertiesResource, String propertiesFile*/) throws ServletException {
		//System.out.println("QueryOn.doInit()...");
		String propertiesResource = null;
		String propertiesFile = null;
		try {
			prop.clear();
			UpdatePluginUtils.clearWarnings(context, ATTR_INIT_ERRORS);

			setContextPathInfo(context, Protocol.http);
			prop.load(IOUtil.getResourceAsStream(DEFAULT_PROPERTIES_VALUES_RESOURCE));

			{
				ServletConfig config = getServletConfig();
				propertiesResource = config.getInitParameter(INITP_PROPERTIES_RESOURCE);

				if(propertiesResource==null) {
					propertiesFile = config.getInitParameter(INITP_PROPERTIES_FILE);
					if(propertiesFile==null) {
						propertiesFile = System.getProperty(SYSPROP_PROPERTIES_PATH);
						if(propertiesFile==null) {
							propertiesFile = System.getenv(ENV_PROPERTIES_PATH);
							if(propertiesFile==null) {
								propertiesResource = DEFAULT_PROPERTIES_RESOURCE;
								log.info("queryon resource config: "+propertiesResource+" [using DEFAULT_PROPERTIES_RESOURCE]");
							}
							else {
								log.info("queryon file config: "+propertiesFile+" [using env '"+ENV_PROPERTIES_PATH+"']");
							}
						}
						else {
							log.info("queryon file config: "+propertiesFile+" [using sysprop '"+SYSPROP_PROPERTIES_PATH+"']");
						}
					}
					else {
						log.info("queryon file config: "+propertiesFile+" [using "+INITP_PROPERTIES_FILE+"]");
					}
				}
				else {
					log.info("queryon resource config: "+propertiesResource+" [using "+INITP_PROPERTIES_RESOURCE+"]");
				}
			}
			
			if(propertiesResource!=null) {
				log.info("loading properties: "+propertiesResource);
				prop.load(IOUtil.getResourceAsStream(propertiesResource));
			}
			else if(propertiesFile!=null) {
				log.info("loading properties file: "+propertiesFile);
				prop.load(new FileInputStream(propertiesFile));
			}
			else {
				log.warn("no properties config loaded");
			}

			discoveryMode = Utils.getPropBool(prop, PROP_DISCOVERY_MODE, discoveryMode);
			if(discoveryMode) {
				log.info("discovery-mode is active");
			}
			debugMode = Utils.getPropBool(prop, PROP_DEBUG_MODE, debugMode);
			if(debugMode) {
				log.warn("debug-mode is active. DO NOT use in a production environment");
			}
			DumpSyntaxRegistry.setSyntaxesResource(DEFAULT_SYNTAXES_RESOURCE);
			DumpSyntaxRegistry.addSyntaxes(prop.getProperty(PROP_XTRASYNTAXES, DEFAULT_XTRA_SYNTAXES));
			log.info("syntaxes: "+StringUtils.getClassSimpleNameListT( DumpSyntaxRegistry.getSyntaxes()) );
			
			Map<String, SchemaModel> models = new LinkedHashMap<String, SchemaModel>();
			List<String> modelIds = getDeclaredModels();
			if(modelIds!=null) {
				log.info("modelIds="+modelIds);
				List<String> modelsGrabbed = new ArrayList<String>();
				for(String id: modelIds) {
					if(id==null || id.trim().isEmpty() || id.equals("null")) {
						String msg = "invalid model id: '"+id+"'";
						log.warn(msg);
						throw new ServletException(msg);
					}
					else {
						String modelWarningsKey = id+"."+ATTR_INIT_ERRORS;
						if( grabModel(models, id) ) {
							modelsGrabbed.add(id);
							//context.removeAttribute(modelWarningsKey);
							UpdatePluginUtils.removeWarning(context, ATTR_INIT_ERRORS, null, modelWarningsKey);
						}
						else {
							//context.setAttribute(modelWarningsKey, "Error grabbing model '"+id+"'");
							UpdatePluginUtils.putWarning(context, ATTR_INIT_ERRORS, null, modelWarningsKey, "Error grabbing model '"+id+"'");
						}
					}
				}
				//log.info("modelsGrabbed="+modelsGrabbed);
				String defaultModel = prop.getProperty(PROP_MODELS_DEFAULT);
				if(defaultModel==null) {
					if(modelIds.size()>1) {
						String msg = "multi-model instance must define a default model [prop '"+PROP_MODELS_DEFAULT+"']";
						log.warn(msg);
						throw new ServletException(msg);
					}
					defaultModel = modelIds.get(0);
				}
				if(!modelsGrabbed.contains(defaultModel)) {
					String msg = "unknown default model '"+defaultModel+"'";
					log.warn(msg);
					defaultModel = null;
					throw new ServletException(msg);
				}
				/*if(defaultModel==null && modelsGrabbed.size()>2) {
					defaultModel = modelsGrabbed.get(0);
					log.warn("null default model [prop '"+PROP_MODELS_DEFAULT+"'], defaultModel set to '"+defaultModel+"'");
				}*/
				SchemaModelUtils.setDefaultModelId(context, defaultModel);
				log.info("defaultmodel="+defaultModel+" [grabbed: "+modelsGrabbed+"]");
			}
			else {
				String defaultModel = null; // XXX: use DEFAULT_MODELID? 
				boolean grabbed = grabModel(models, defaultModel);
				if(!grabbed) {
					String modelWarningsKey = defaultModel+"."+ATTR_INIT_ERRORS;
					//context.setAttribute(modelWarningsKey, "Error grabbing model '"+defaultModel+"'");
					UpdatePluginUtils.putWarning(context, ATTR_INIT_ERRORS, null, modelWarningsKey, "Error grabbing model '"+defaultModel+"'");
				}
				SchemaModelUtils.setDefaultModelId(context, defaultModel);
				log.info("defaultmodel="+defaultModel+" [single-model]");
			}
			//log.debug("charset: "+Charset.defaultCharset());
			SchemaModelUtils.setModels(context, models);
			//servletContext = context;
			//model = SchemaModelUtils.getDefaultModel(context);
			DumpSyntaxUtils dsutils = new DumpSyntaxUtils(prop);
			
			initFromProperties(dsutils);
			
			QOnContextUtils.setProperties(context, prop);
			QOnContextUtils.setDumpSyntaxUtils(context, dsutils);
			
			Map<String, List<String>> schemasByModel = new HashMap<String, List<String>>();
			QOnContextUtils.setSchemasByModel(context, schemasByModel);
			
			runOnStartupProcessors(context);
			
			setupUpdatePlugins(context);
			
			// XXX runOnStartupPostProcessors(context); //??
			
			initModelsMetadata(models);
		} catch (Exception e) {
			String message = e.toString()+" "+
				(propertiesResource!=null?"[prop resource: "+propertiesResource+"]":"")+
				(propertiesFile!=null?"[prop file: "+propertiesFile+"]":"")+
				"[contextPath: "+prop.getProperty(PROP_CONTEXT_PATH)+"]"+
				"[servlet: "+this.getClass().getSimpleName()+"]";
			log.error(message);
			log.debug(message, e);
			UpdatePluginUtils.putWarning(context, ATTR_INIT_ERRORS, null, "[init]", e.toString());
			throw new ServletException(message, e);
		} catch (Error e) {
			log.error(e.toString());
			log.debug(e.toString(), e);
			UpdatePluginUtils.putWarning(context, ATTR_INIT_ERRORS, null, "[init]", e.toString());
			throw e;
		}
	}
	
	protected List<String> getDeclaredModels() {
		return Utils.getStringListFromProp(prop, PROP_MODELS, ",");
	}
	
	protected void initFromProperties(DumpSyntaxUtils dsutils) {
		//log.debug("quote:: "+DBMSResources.instance().getIdentifierQuoteString());
		validateFilterColumnNames = Utils.getPropBool(prop, PROP_VALIDATE_FILTERCOLNAME, validateFilterColumnNames);
		
		SQL.validateOrderColumnNames = Utils.getPropBool(prop, PROP_VALIDATE_ORDERCOLNAME, SQL.validateOrderColumnNames);
		
		//SQL.sqlIdDecorator = new StringDecorator.StringQuoterDecorator(DBMSResources.instance().getIdentifierQuoteString());
		boolean useIdDecorator = Utils.getPropBool(prop, PROP_SQL_USEIDDECORATOR, true);
		if(!useIdDecorator) {
			log.warn("sqlIdDecorator: will not use decorator [prop "+PROP_SQL_USEIDDECORATOR+"]");
			SQL.sqlIdDecorator = new StringDecorator.StringQuoterDecorator("");
		}
		
		// init date formats
		SQL.initDateFormats(dsutils);
		
		//xSetRequestUtf8 = Utils.getPropBool(prop, PROP_X_REQUEST_UTF8, xSetRequestUtf8);
		
		initLimitsFromProperties(dsutils);
		
		SQLUtils.setProperties(prop);
		
		ShiroUtils.init(prop);
	}

	void initLimitsFromProperties(DumpSyntaxUtils dsutils) {
		defaultLimit = Utils.getPropInt(prop, QueryOn.PROP_DEFAULT_LIMIT);
		int configuredMaxLimit = Utils.getPropInt(prop, QueryOn.PROP_MAX_LIMIT, RequestSpec.DEFAULT_LIMIT);
		maxLimit = resolveMaxLimit(defaultLimit, configuredMaxLimit, QueryOn.PROP_DEFAULT_LIMIT, QueryOn.PROP_MAX_LIMIT);
		if(maxLimit != configuredMaxLimit) {
			prop.setProperty(QueryOn.PROP_MAX_LIMIT, String.valueOf(maxLimit));
		}

		if(dsutils!=null) {
			for(String syntaxId: dsutils.getSyntaxIds()) {
				resolveAndUpdateSyntaxMaxLimit(syntaxId);
			}
		}
	}

	void resolveAndUpdateSyntaxMaxLimit(String syntaxId) {
		String syntaxDefaultProp = QueryOn.PROP_DEFAULT_LIMIT+"."+syntaxId;
		String syntaxMaxProp = QueryOn.PROP_MAX_LIMIT+"."+syntaxId;
		Integer syntaxDefaultLimit = Utils.getPropInt(prop, syntaxDefaultProp, defaultLimit);
		int configuredSyntaxMaxLimit = Utils.getPropInt(prop, syntaxMaxProp, maxLimit);
		int resolvedSyntaxMaxLimit = resolveMaxLimit(syntaxDefaultLimit, configuredSyntaxMaxLimit, syntaxDefaultProp, syntaxMaxProp);
		if(resolvedSyntaxMaxLimit != configuredSyntaxMaxLimit) {
			prop.setProperty(syntaxMaxProp, String.valueOf(resolvedSyntaxMaxLimit));
		}
	}
	
	boolean grabModel(Map<String, SchemaModel> models, String id) {
		try {
			models.put(id, modelGrabber(prop, id));
			return true;
		}
		catch(Exception e) {
			log.error("Error initting model '"+id+"': "+e);
			log.warn("Error initting model '"+id+"': "+e.getMessage(), e);
		}
		return false;
	}
	
	void initModelsMetadata(Map<String, SchemaModel> models) throws ClassNotFoundException, SQLException, NamingException {
		for(Entry<String, SchemaModel> e: models.entrySet()) {
			SchemaModel sm = e.getValue();
			if(! QOnModelUtils.isModelMetadataSet(sm)) {
				Connection conn = null;
				try {
					conn = DBUtil.initDBConn(prop, e.getKey());
					QOnModelUtils.setModelMetadata(sm, e.getKey(), conn);
					// warn if dialect is null
					if(sm.getSqlDialect()==null) {
						log.warn("model '"+sm.getModelId()+"': sqldialect is null");
					}
				}
				finally {
					ConnectionUtil.closeConnection(conn);
				}
			}
		}
	}

	void setupUpdatePlugins(ServletContext context) {
		updatePlugins.clear();
		List<String> defaultUpdatePluginsStrList = Utils.getStringListFromProp(prop, PROP_UPDATE_PLUGINS, ",");
		
		Map<String, SchemaModel> models = SchemaModelUtils.getModels(context);
		for(Map.Entry<String,SchemaModel> entry: models.entrySet()) {
			String modelId = entry.getKey();
			
			List<String> updatePluginsStrList = Utils.getStringListFromProp(prop, "queryon."+modelId+".update-plugins", ",");
			if(updatePluginsStrList==null) {
				updatePluginsStrList = defaultUpdatePluginsStrList;
			}
			
			SchemaModel sm = entry.getValue();
			List<UpdatePlugin> plugins = setupUpdatePlugins(context, sm, modelId, updatePluginsStrList);
			updatePlugins.put(modelId, plugins);
		}
		
		QOnContextUtils.setUpdatePlugins(context, updatePlugins);
	}
	
	List<UpdatePlugin> setupUpdatePlugins(ServletContext context, SchemaModel model, String modelId, List<String> updatePluginList) {
		if(updatePluginList==null) { return null; }

		List<UpdatePlugin> plugins = new ArrayList<UpdatePlugin>();
		List<String> updatePluginsStr = new ArrayList<String>();
		List<UpdatePlugin> activePlugins = new ArrayList<UpdatePlugin>();
		
		for(String upPluginStr: updatePluginList) {
			UpdatePlugin up = (UpdatePlugin) Utils.getClassInstance(upPluginStr, DEFAULT_CLASSLOADING_PACKAGES);
			up.setSchemaModel(model);
			up.setModelId(modelId);
			up.setProperties(prop);
			plugins.add(up);
			updatePluginsStr.add(up.getClass().getSimpleName());
		}
		
		log.info("initting update-plugins"+(modelId!=null?" [model="+modelId+"]":"")+": "+updatePluginsStr);

		String warnKey = UpdatePluginUtils.ATTR_INIT_WARNINGS_PREFIX+"."+modelId;
		
		int warnCount = 0;
		try {
			Connection conn = DBUtil.initDBConn(prop, modelId, model);
			UpdatePluginUtils.clearWarnings(context, warnKey);
			
			for(UpdatePlugin up: plugins) {
				try {
					up.setConnection(conn);
					up.onInit(context);
					activePlugins.add(up);
				}
				catch(RuntimeException e) {
					String message = "Exception starting update-plugin "+up.getClass().getSimpleName()+" [model="+modelId+"]";
					log.warn(message+": "+e);
					log.debug(message+": "+e, e);
					UpdatePluginUtils.putWarning(context, warnKey, null, "[init-plugin."+( ++warnCount)+"]", message);
				}
			}
			
			ConnectionUtil.closeConnection(conn);
		}
		catch(Exception e) {
			String message = "Exception starting update-plugin [model="+modelId+"]: "+e;
			log.warn(message);
			log.info(message, e);
			UpdatePluginUtils.putWarning(context, warnKey, null, "[init-plugin."+( ++warnCount)+"]", message);
		}

		log.info("active update-plugins"+(modelId!=null?" [model="+modelId+"]":"")+": "+StringUtils.getClassSimpleNameListFromObjectList(activePlugins));
		
		return activePlugins;
	}
	
	void runOnStartupProcessors(ServletContext context) {
		//XXXdone option to reload properties & re-execute processors? see: manage/reload
		List<String> procsOnStartupDefault = Utils.getStringListFromProp(prop, PROP_PROCESSORS_ON_STARTUP, ",");
		Map<String, SchemaModel> models = SchemaModelUtils.getModels(context);
		for(Map.Entry<String,SchemaModel> entry: models.entrySet()) {
			String modelId = entry.getKey();
			
			List<String> procsOnStartupList = Utils.getStringListFromProp(prop, "queryon."+modelId+".processors-on-startup", ",");
			if(procsOnStartupList==null) {
				procsOnStartupList = procsOnStartupDefault;
			}
			
			if(procsOnStartupList!=null) {
				for(String proc: procsOnStartupList) {
					runProcessor(proc, context, modelId);
				}
			}
		}
	}
	
	void runProcessor(String processorClass, ServletContext context, String modelId) {
		try {
			log.info("Running startup processor '"+processorClass+"' [model="+modelId+"]");
			ProcessorServlet.doProcess(processorClass, context, modelId);
		}
		catch(Exception e) {
			log.warn("Exception executing processor on startup [proc="+processorClass+"; model="+modelId+"]: "+e);
			log.debug("Exception executing processor on startup [proc="+processorClass+"; model="+modelId+"]: "+e.getMessage(), e);
			//XXX: fail on error?
		}
	}

	static String getModelPrefix(Properties prop, String modelId) {
		String prefix = QON_PROP_PREFIX+(modelId!=null?"."+modelId:"");
		//log.info("getModelPrefix: modelId = "+modelId+" ; prefix = "+prefix);
		return prefix;
	}
	
	//XXX: move to SchemaModelUtils?
	static SchemaModel modelGrabber(Properties prop, String modelId) throws ClassNotFoundException, SQLException, NamingException {
		final String modelPrefix = getModelPrefix(prop, modelId);
		//DBMSResources.instance().setup(prop);

		List<String> grabClassesDefs = Utils.getStringListFromProp(prop, modelPrefix+SUFFIX_GRABBERS, ",");
		if(grabClassesDefs!=null) {
			SchemaModel sm = null;
			int grabCount = 0;
			for(String grabDef: grabClassesDefs) {
				grabCount++;
				String grabClassName = grabDef;
				String grabPrefix = null;
				List<String> partz = Utils.getStringList(grabDef, ":");
				if(partz.size()>1) {
					grabClassName = partz.get(0);
					grabPrefix = partz.get(1);
				}
				log.info("grabbing model [#" + grabCount + "]: "+grabClassName+" [modelId="+modelId+"; modelPrefix="+modelPrefix+
					(grabPrefix!=null?" ; grabPrefix="+grabPrefix:"") + "]");
				SchemaModel sm2 = modelGrabber(prop, grabClassName, grabPrefix, modelId);
				sm = SchemaModelUtils.mergeModels(sm, sm2);
			}
			return sm;
		}
		else {
			String grabClassDef = prop.getProperty(modelPrefix+SUFFIX_GRABCLASS);
			String grabClassName = grabClassDef;
			String grabPrefix = null;
			if(grabClassDef==null) {
				grabClassDef = prop.getProperty(QON_PROP_PREFIX+SUFFIX_GRABCLASS);
				if(grabClassDef==null) {
					log.info("grab class not defined [modelId="+modelId+"; modelPrefix="+modelPrefix+"]. Using "+EMPTY_MODEL_GRABCLASS); //EmptyModelGrabber
					grabClassName = EMPTY_MODEL_GRABCLASS;
				}
				else {
					List<String> partz = Utils.getStringList(grabClassDef, ":");
					if(partz.size()>1) {
						grabClassName = partz.get(0);
						grabPrefix = partz.get(1);
					}
					log.info("grabbing model: "+grabClassName+" [modelId="+modelId+"; modelPrefix="+QON_PROP_PREFIX+" (default)"+
						(grabPrefix!=null?" ; grabPrefix="+grabPrefix:"") + "]");
				}
				/*log.info("grab class not defined [prop '"+modelPrefix+SUFFIX_GRABCLASS+"']. Using empty model");
				DBMSResources.instance().setup(prop);
				SchemaModel sm = new SchemaModel();
				setModelProperties(sm, prop, modelId);
				return sm;*/
			}
			else {
				List<String> partz = Utils.getStringList(grabClassDef, ":");
				if(partz.size()>1) {
					grabClassName = partz.get(0);
					grabPrefix = partz.get(1);
				}
				log.info("grabbing model: "+grabClassName+" [modelId="+modelId+"; modelPrefix="+modelPrefix+
					(grabPrefix!=null?" ; grabPrefix="+grabPrefix:"")+"]");
			}
			SchemaModel sm = modelGrabber(prop, grabClassName, grabPrefix, modelId);
			return sm;
		}
	}

	static SchemaModel modelGrabber(Properties prop, String grabClassName, String grabPrefix, String modelId) throws ClassNotFoundException, SQLException, NamingException {
		
		SchemaModelGrabber schemaGrabber = (SchemaModelGrabber) Utils.getClassInstance(grabClassName, DEFAULT_CLASSLOADING_PACKAGES);
		if(schemaGrabber==null) {
			String message = "schema grabber class '"+grabClassName+"' not found"
					//+" [prop '"
					//+(!PROP_GRABCLASS.equals(grabClassProp)?grabClassProp+"' or '":"")
					//+PROP_GRABCLASS+"']"
					;
			log.warn(message);
			throw new RuntimeException(message);
		}
		
		DBMSResources.instance().setup(prop);
		if(grabPrefix!=null) {
			schemaGrabber.setPropertiesPrefix(grabPrefix);
		}
		schemaGrabber.setProperties(prop);
		
		Connection conn = null;
		try {
		if(schemaGrabber.needsConnection()) {
			conn = DBUtil.initDBConn(prop, modelId);
			//DBMSResources.instance().updateMetaData(conn.getMetaData());
			schemaGrabber.setConnection(conn);
		}
		SchemaModel sm = schemaGrabber.grabSchema();
		//setModelProperties(sm, prop, modelId);
		sm.setModelId(modelId);
		//String dialect = prop.getProperty(prefix+SUFFIX_SQLDIALECT);
		String dialect = prop.getProperty(PROP_SQLDIALECT);
		if(dialect!=null) {
			log.info("setting sql-dialect: "+dialect);
			if(!DBMSResources.instance().getDbIds().contains(dialect)) {
				log.warn("invalid sql-dialect: "+dialect);
			}
			else {
				sm.setSqlDialect(dialect);
			}
		}
		/*else if(sm.getSqlDialect()==null && conn!=null) {
			dialect = DBMSResources.instance().detectDbId(conn.getMetaData(), false);
			sm.setSqlDialect(dialect);
		}*/
		//DBMSResources.instance().updateDbId(sm.getSqlDialect()); //XXX: should NOT be a singleton
		
		if(conn!=null) {
			QOnModelUtils.setModelMetadata(sm, modelId, conn);
		}
		return sm;
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}

	/*protected static void setModelProperties(SchemaModel sm, Properties prop, String modelId) {
		sm.setModelId(modelId);
		//String dialect = prop.getProperty(prefix+SUFFIX_SQLDIALECT);
		String dialect = prop.getProperty(PROP_SQLDIALECT);
		if(dialect!=null) {
			log.info("setting sql-dialect: "+dialect);
			sm.setSqlDialect(dialect);
		}
	}*/

	protected void doFacade(HttpServletRequest req, HttpServletResponse resp)
			throws ServletException, IOException {
		try {
			doService(req, resp);
		}
		catch(InternalServerException e) {
			handleException(req, resp, e);
		}
		catch(ForbiddenException e) {
			handleException(req, resp, e);
			// XXX if currentUser not authenticated, throw 401/Unauthorized ?
			//int status = e.isAuthenticated() ? e.getCode() : HttpServletResponse.SC_UNAUTHORIZED;
			//WebUtils.writeException(resp, e, status, debugMode);
		}
		catch(BadRequestException e) {
			handleException(req, resp, e);
		}
		catch(RuntimeException e) {
			//e.printStackTrace();
			throw new ServletException(e);
		}
		catch(ServletException e) {
			//e.printStackTrace();
			throw e;
		}
	}
	
	protected void setFeatures(HttpServletRequest req, DatabaseMetaData dbmd) {
		DBMSResources res = DBMSResources.instance();
		DBMSFeatures feat = res.getSpecificFeatures(dbmd);
		req.setAttribute(RequestSpec.ATTR_DBMS_FESTURES, feat);
	}

	protected void handleException(HttpServletRequest req, HttpServletResponse resp, BadRequestException e) throws IOException {
		if(!resp.isCommitted()) {
			WebUtils.writeException(req, resp, e, debugMode);
		}
		else {
			log.warn("handleException: response already committed. Exception not returned: "+e, e);
		}
	}
	
	protected RequestSpec getRequestSpec(HttpServletRequest req) throws ServletException, IOException {
		DumpSyntaxUtils dsutils = QOnContextUtils.getDumpSyntaxUtils(req.getServletContext());
		int minUrlParts = discoveryMode ? 0 : 1;
		return new RequestSpec(dsutils, req, prop, 0, QueryOn.DEFAULT_OUTPUT_SYNTAX, true, minUrlParts, null);
	}
	
	protected void doService(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
		//log.info(">> pathInfo: "+req.getPathInfo()+" ; method: "+req.getMethod());
		
		try {

			/*if(xSetRequestUtf8) {
				try {
					String origCharset = req.getCharacterEncoding();
					log.debug("setting request encoding to UTF-8 [was: "+origCharset+"]");
					req.setCharacterEncoding(UTF8);
					//resp.setCharacterEncoding(UTF8);
				} catch (UnsupportedEncodingException e) {
					log.warn("Exception on setCharacterEncoding: "+e.getMessage(), e);
				}
			}*/
			
			RequestSpec reqspec = getRequestSpec(req);
			log.info(">> pathInfo: "+req.getPathInfo()+" ; method: "+req.getMethod()+
					( (reqspec.httpMethod!=null && !reqspec.httpMethod.equals(req.getMethod())?" ; final-method: "+reqspec.httpMethod:"") )
					);
			//log.info("object: ["+reqspec.object+"]");
			if(discoveryMode && MiscUtils.isNullOrEmpty(reqspec.object)) {
				boolean redirected = discoveryModeRootRedirect(req, resp);
				if(redirected) {
					return;
				}
			}
			//XXX app-specific xtra parameters, like auth properties? app should extend QueryOn & implement addXtraParameters
			
			SchemaModel model = SchemaModelUtils.getModel(getServletContext(), reqspec.getModelId());
			
			final String otype;
			final ActionType atype; //XXX: add ActionType to RequestSpec
			final DBIdentifiable dbobj;
			//StatusObject sobject = StatusObject.valueOf(reqspec.object)
			//XXX should status object names have special syntax? like meta:table, meta:fk
			
			boolean isStatusObject = isStatusObject(reqspec.object);
			boolean isPrivilegedAction = false;
			//DBObjectType statusType = null;
			if(isStatusObject) {
				//if(statusType!=null && Arrays.asList(STATUS_OBJECTS).contains(statusType)) { //test if STATUS_OBJECTS contains statusType ?
				otype = reqspec.object.toUpperCase();
				atype = ActionType.STATUS;
				//statusType = statusObject(reqspec.object);
				dbobj = null;
			}
			else {
				ActionType atypeTmp = getPrivilegedAction(reqspec.object, reqspec.httpMethod);
				if(atypeTmp!=null) {
					atype = atypeTmp;
					//otype = (reqspec.getParams().size()>0) ? String.valueOf(reqspec.getParams().get(0)) : atype.name();
					otype = atype.objectType();
					dbobj = null;
					isPrivilegedAction = true;
				}
				else {
					if(model==null) {
						throw new InternalServerException("null model [modelId="+reqspec.getModelId()+"]");
					}
					
					dbobj = SchemaModelUtils.getDBIdentifiableBySchemaAndName(model, reqspec);
					if(dbobj==null) {
						throw new NotFoundException("object not found: "+reqspec.object);
					}
					atype = getActionType(reqspec, dbobj);
					if(atype.equals(ActionType.EXECUTE)) {
						otype = DBObjectType.EXECUTABLE.name();
					}
					else {
						otype = QueryOn.getObjectType(dbobj);
					}
				}
			}
			
			if(atype.isModelRequired() && model==null) {
				throw new InternalServerException("null model [modelId="+reqspec.getModelId()+"]");
			}
			
			//log.info("atype: "+atype+" ; otype: "+otype);
			Subject currentUser = ShiroUtils.getSubject(prop, req);
			Connection conn = null;
			
			//log.info("is shiro enabled? [shiroEnabled="+isShiroEnabled()+";atype="+atype+"]");
			//ShiroUtils.checkPermission(currentUser, otype+":"+atype, reqspec.object);
			boolean permitted = false;
			if(atype.isSpecificAuthEnabled()) {
				log.debug("ActionType ["+atype+"]: will use specific authorization");
			}
			else {
				permitted = isPermitted(currentUser, otype, atype, reqspec.object);
				if(discoveryMode) {
					if(! isPrivilegedAction) {
						List<String> allowedMethods = getAllowedMethods(currentUser, otype, reqspec.object);
						resp.addHeader(ResponseSpec.HEADER_ALLOW, Utils.join(allowedMethods, ", "));
					}
				}
				if(!permitted) {
					if( (atype==ActionType.UPDATE || atype == ActionType.INSERT) && validateUpdateColumnPermissions) {
						// should validate columns on doInsert/doUpdate
					}
					else {
						ShiroUtils.throwPermissionException(currentUser, otype+":"+atype, reqspec.object);
					}
				}
			}
			if(atype==ActionType.MANAGE || atype==ActionType.PLUGIN_ACTION ||
				(atype==ActionType.STATUS && isShiroEnabled())) {
				// depends on current user & may change at any time: don't cache
				resp.setHeader("Cache-Control", "private, no-cache");
			}
			/*else if(isShiroEnabled()) {
				// responses depend on the current user: shared caches must not store them & browser cache is per session
				String cacheControl = resp.getHeader("Cache-Control");
				if(cacheControl!=null && !cacheControl.contains("private")) {
					resp.setHeader("Cache-Control", "private, "+cacheControl);
				}
				resp.addHeader("Vary", "Cookie");
			}*/
			switch (atype) {
			case SELECT: {
				Relation rel = (Relation) dbobj;
				if(rel==null) {
					log.warn("strange... rel is null");
					rel = SchemaModelUtils.getRelation(model, reqspec, true); //XXX: option to search views based on property?
				}
				if(currentUser!=null && ! ShiroUtils.isPermitted(currentUser, doNotCheckGrantsPermission)) {
					checkGrantsAndRolesMatches(currentUser, PrivilegeType.SELECT, rel);
				}
				doSelect(model, rel, reqspec, currentUser, resp, false);
				}
				break;
			case SELECT_ANY:
				try {
					conn = DBUtil.initDBConn(prop, reqspec.getModelId(), true);
					DatabaseMetaData dbmd = conn.getMetaData();
					setFeatures(req, dbmd);
					Query relation = getQuery(req, reqspec, currentUser, conn);
					addFilenameHeader(resp, relation, reqspec);
					
					if(preventChangesFromSelectAny) {
						boolean ddiit = dbmd.dataDefinitionIgnoredInTransactions();
						boolean ddctc = dbmd.dataDefinitionCausesTransactionCommit();
						if(ddiit || ddctc) {
							throw new BadRequestException("can't select any "+
								"[dataDefinitionIgnoredInTransactions=="+ddiit+"]"+
								"[dataDefinitionCausesTransactionCommit=="+ddctc+"]"
								);
						}
					}
					/*
					sets read-only...
					https://docs.oracle.com/javase/8/docs/api/java/sql/Connection.html#setReadOnly-boolean-
					*/
					//boolean prevReadOnly = conn.isReadOnly();
					//if(!prevReadOnly) { conn.setReadOnly(true); }
					boolean sqlCommandExecuted = trySqlCommand(relation, conn, reqspec, resp);
					if(!sqlCommandExecuted) {
						DBObjectUtils.updateQueryParameters(relation, conn);
						doSelect(model, relation, reqspec, currentUser, conn, resp, true);
					}
					// org.postgresql.util.PSQLException: Cannot change transaction read-only property in the middle of a transaction
					//if(!prevReadOnly) { conn.setReadOnly(false); }
				}
				catch(RuntimeException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				catch(SQLException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				finally {
					DBUtil.doRollback(conn);
					ConnectionUtil.closeConnection(conn);
				}
				break;
			case VALIDATE_ANY:
				try {
					conn = DBUtil.initDBConn(prop, reqspec.getModelId());
					setFeatures(req, conn.getMetaData());
					Query relation = getQuery(req, reqspec, currentUser, conn);
					boolean asQuery = RequestSpec.getBoolValue(req.getParameter(PARAM_ASQUERY));
					doValidate(relation, reqspec, currentUser, asQuery, conn, resp);
				}
				catch(RuntimeException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				catch(SQLException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				finally {
					ConnectionUtil.closeConnection(conn);
				}
				break;
			case EXPLAIN_ANY:
				try {
					conn = DBUtil.initDBConn(prop, reqspec.getModelId());
					setFeatures(req, conn.getMetaData());
					Query relation = getQuery(req, reqspec, currentUser, conn);
					DBObjectUtils.updateQueryParameters(relation, conn);
					doExplain(relation, reqspec, currentUser, conn, resp);
				}
				catch(RuntimeException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				catch(SQLException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				finally {
					ConnectionUtil.closeConnection(conn);
				}
				break;
			case SQL_ANY:
				try {
					conn = DBUtil.initDBConn(prop, reqspec.getModelId());
					setFeatures(req, conn.getMetaData());
					Query relation = getQuery(req, reqspec, currentUser, conn);
					addFilenameHeader(resp, relation, reqspec);
					
					boolean sqlCommandExecuted = trySqlCommand(relation, conn, reqspec, resp);
					if(!sqlCommandExecuted) {
						DBObjectUtils.updateQueryParameters(relation, conn);
						doSql(model, relation, reqspec, currentUser, conn, resp);
					}
				}
				catch(RuntimeException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				catch(SQLException e) {
					throw new BadRequestException(e.getMessage(), e);
				}
				finally {
					ConnectionUtil.closeConnection(conn);
				}
				break;
			case EXECUTE:
				ExecutableObject eo = (ExecutableObject) dbobj;
				if(eo==null) {
					throw new IllegalStateException("Executable must not be null [object="+reqspec.object+"]");
					//log.warn("strange... eo is null");
					//eo = SchemaModelUtils.getExecutable(model, reqspec);
				}
				checkGrantsAndRolesMatches(currentUser, PrivilegeType.EXECUTE, eo);
				doExecute(eo, reqspec, currentUser, resp);
				break;
			case INSERT: {
				doInsert((Relation) dbobj, reqspec, model.getSqlDialect(), currentUser, permitted, resp);
				}
				break;
			case UPDATE: {
				doUpdate((Relation) dbobj, reqspec, currentUser, permitted, resp);
				}
				break;
			case DELETE: {
				doDelete((Relation) dbobj, reqspec, currentUser, resp);
				}
				break;
			case STATUS:
				doStatus(model, otype, reqspec, currentUser, resp);
				break;
			case MANAGE:
				doManage(model, reqspec, currentUser, req, resp);
				break;
			case PLUGIN_ACTION: {
				doPluginAction(model, reqspec, currentUser, resp);
				}
				break;
			default:
				throw new BadRequestException("Unknown action type: "+atype); 
			}
			postService(model, reqspec, req, resp);
		}
		catch(InternalServerException e) {
			//log.warn(e, e);
			log.warn(e.getClass().getSimpleName()+" [ISE]["+e.getCode()+"]: "+e.getMessage());
			//log.debug(e.getClass().getSimpleName()+" ["+e.getCode()+"]: "+e.getMessage(), e);
			throw e;
		}
		catch(BadRequestException e) {
			//XXX: do not log exception!
			log.warn(e.getClass().getSimpleName()+" [BRE]["+e.getCode()+"]: "+e.getMessage());
			//log.debug(e.getClass().getSimpleName()+" ["+e.getCode()+"]: "+e.getMessage(), e);
			throw e;
		}
		catch(SQLException e) {
			//log.warn(e, e);
			log.warn(e.getClass().getSimpleName()+" [SQLException]: "+e.getMessage());
			//log.debug(e.getClass().getSimpleName()+" [SQLException]: "+e.getMessage(), e);
			throw new InternalServerException(e.getClass().getSimpleName()+" [SQLException]: "+e.getMessage(), e);
		}
		catch(IOException e) {
			throw new ServletException(e);
		}
		catch(ClassNotFoundException e) {
			throw new ServletException(e);
		}
		catch(NamingException e) {
			log.warn(e.getClass().getSimpleName()+" [NamingException]: "+e.getMessage(), e);
			throw new InternalServerException(e.getClass().getSimpleName()+" [NamingException]: "+e.getMessage(), e);
			//throw new ServletException(e);
		}
		catch(IntrospectionException e) {
			throw new ServletException(e);
		}
		catch(Throwable e) {
			throw new ServletException(e);
		}
	}
	
	void addFilenameHeader(HttpServletResponse resp, Relation relation, RequestSpec reqspec) {
		resp.addHeader(ResponseSpec.HEADER_CONTENT_DISPOSITION, "attachment; filename=queryon_"
			+relation.getName() //XXX add parameter values? filters? -- ,maybe filters is too much
			+"."+reqspec.outputSyntax.getDefaultFileExtension());
	}

	public boolean discoveryModeRootRedirect(HttpServletRequest req, HttpServletResponse resp) {
		// https://developer.mozilla.org/en-US/docs/Web/HTTP/Redirections
		resp.setStatus(HttpServletResponse.SC_MOVED_TEMPORARILY);
		String location = prop.getProperty(PROP_SERVLET_PATH);
		if(location!=null) {
			if(!location.endsWith("/")) {
				location += "/";
			}
			location += DBObjectType.ANY.toString().toLowerCase();
			resp.setHeader(ResponseSpec.HEADER_LOCATION, location);
			log.info("discovery-mode: location: " + location);
			return true;
		}
		log.warn("discovery-mode: prop '"+PROP_SERVLET_PATH+" is null'");
		return false;
	}

	ActionType getPrivilegedAction(String object, String httpMethod) {
		for(ActionType at: ActionType.values()) {
			if(at.slug().equals(object)) {
				if(! at.isMethodAllowed(httpMethod)) {
					// XXX use 405: SC_METHOD_NOT_ALLOWED?
					throw new BadRequestException(object+": method "+httpMethod+" not allowed");
				}
				return at;
			}
		}
		return null;
	}
	
	protected ActionType getActionType(RequestSpec reqspec, DBIdentifiable dbobj) {
		if(dbobj instanceof Relation) {
			return getRelationActionType(reqspec.httpMethod);
		}
		if(dbobj instanceof ExecutableObject) {
			//XXX only if POST method? GET if there are no side-effects? DETERMINISTIC?
			if(!reqspec.httpMethod.equals(METHOD_POST) && !reqspec.httpMethod.equals(METHOD_GET)) {
				throw new BadRequestException("unknown http method: "+reqspec.httpMethod+" [Executable object]");
			}
			return ActionType.EXECUTE;
		}
		throw new BadRequestException("unknown object type: "+dbobj.getClass().getName()+" [obj="+dbobj.getName()+"]");
	}
	
	ActionType getRelationActionType(String httpMethod) {
		if(httpMethod.equals(METHOD_GET)) {
			return ActionType.SELECT;
		}
		if(httpMethod.equals(METHOD_HEAD)) {
			return ActionType.SELECT;
		}
		if(httpMethod.equals(METHOD_POST)) {
			return ActionType.INSERT; //upsert?
		}
		if(httpMethod.equals(METHOD_PATCH)) {
			//XXXdone: PUT should be idempotent ... maybe should be used for INSERT? use PATCH instead of PUT?
			return ActionType.UPDATE;
		}
		if(httpMethod.equals(METHOD_PUT)) {
			// for backward compatibility
			return ActionType.UPDATE;
		}
		else if(httpMethod.equals(METHOD_DELETE)) {
			return ActionType.DELETE;
		}
		else {
			throw new BadRequestException("unknown http method: "+httpMethod+" [Relation object]"); //+" [obj="+dbobj.getName()+"]");
		}
	}
	
	public static void checkGrantsAndRolesMatches(Subject subject, PrivilegeType privilege, Relation rel) {
		boolean check = grantsAndRolesMatches(subject, privilege, rel.getGrants());
		if(!check) {
			String schema = rel.getSchemaName();
			throw new ForbiddenException("no "+privilege+" permission on "+(schema!=null?schema+".":"")+rel.getName(), subject.isAuthenticated());
		}
	}

	public static void checkGrantsAndRolesMatches(Subject subject, PrivilegeType privilege, ExecutableObject eo) {
		boolean check = grantsAndRolesMatches(subject, privilege, eo.getGrants());
		if(!check) {
			throw new ForbiddenException("no "+privilege+" permission on "+eo.getQualifiedName(), subject.isAuthenticated());
		}
	}
	
	public static boolean grantsAndRolesMatches(Subject subject, PrivilegeType privilege, List<Grant> grants) {
		List<Grant> filteredGrants = QOnModelUtils.filterGrantsByPrivilegeType(grants, privilege);
		if(filteredGrants==null || filteredGrants.size()==0) {
			return true;
		}
		Set<String> roles = ShiroUtils.getSubjectRoles(subject);
		//log.info("grantsAndRolesMatches:: privilege: "+privilege+" / filteredGrants: "+filteredGrants);
		//log.info("grantsAndRolesMatches:: roles: "+roles);
		Set<String> mustHaveRoles = new HashSet<String>();
		for(Grant grant: filteredGrants) {
			if(roles.contains(grant.getGrantee())) {
				return true;
			}
			mustHaveRoles.add(grant.getGrantee());
		}
		log.debug("grantsAndRolesMatches: user must have any of "+mustHaveRoles+" roles but only has "+roles+" roles [privilege="+privilege+"]");
		
		return false;
	}

	List<String> getAllowedMethods(Subject currentUser, String otype, String object) {
		List<String> ret = new ArrayList<>();

		DBObjectType dbObjectType = null;
		
		try {
			dbObjectType = DBObjectType.valueOf(otype);
		}
		catch(IllegalArgumentException e) {
			log.warn("getAllowedMethods: otype '"+otype+"' not enum of DBObjectType");
			return ret;
		}

		if(dbObjectType.isRelationType()) {
			if( isPermitted(currentUser, otype, ActionType.SELECT, object) ) {
				ret.add("GET");
			}
			if( isPermitted(currentUser, otype, ActionType.INSERT, object) ) {
				ret.add("POST");
			}
			if( isPermitted(currentUser, otype, ActionType.UPDATE, object) ) {
				ret.add("PATCH");
			}
			if( isPermitted(currentUser, otype, ActionType.DELETE, object) ) {
				ret.add("DELETE");
			}
		}
		return ret;
	}

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
		doFacade(req, resp);
	}
	
	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse resp)
			throws ServletException, IOException {
		doFacade(req, resp);
	}

	//@Override
	protected void doPatch(HttpServletRequest req, HttpServletResponse resp)
			throws ServletException, IOException {
		doFacade(req, resp);
	}

	@Override
	protected void doPut(HttpServletRequest req, HttpServletResponse resp)
			throws ServletException, IOException {
		doFacade(req, resp);
	}

	@Override
	protected void doDelete(HttpServletRequest req, HttpServletResponse resp)
			throws ServletException, IOException {
		doFacade(req, resp);
	}
	
	@Override
	protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
		String method = req.getMethod();
		if (method.equals(METHOD_PATCH)) {
			doPatch(req, resp);
		}
		else {
			super.service(req, resp);
		}
	}

	/*
	protected Query getQuery(HttpServletRequest req, RequestSpec reqspec) throws SQLException {
		return getQuery(req, reqspec, false, null);
	}

	protected Query getQuery(HttpServletRequest req, RequestSpec reqspec, boolean validate, Connection conn) throws SQLException {
		//return getQuery(req, reqspec, true, conn);
		// ...
	}
	
	protected Query getQuery(HttpServletRequest req, RequestSpec reqspec, Subject currentUser, Connection conn) throws SQLException {
		return getQuery(req, reqspec, currentUser, conn, true);
	}
	*/
	
	static final String PARAM_NAME = "name";
	static final String PARAM_SQL = "sql";
	static final String PARAM_ASQUERY = "asquery";

	// XXX should use RequestSpec for parameters?
	protected Query getQuery(HttpServletRequest req, RequestSpec reqspec, Subject currentUser, Connection conn) throws SQLException {
		Query relation = new QonQuery();
		String name = req.getParameter(PARAM_NAME);
		/*if(name==null || name.equals("")) {
			throw new BadRequestException("parameter 'name' undefined");
		}*/
		String sql = req.getParameter(PARAM_SQL);
		if(sql==null || sql.equals("")) {
			throw new BadRequestException("parameter 'sql' undefined");
		}
		if(name!=null && !name.equals("")) {
			relation.setName(name);
		}
		relation.setQuery(sql);
		//XXXxx: validate first & return number of parameters?
		//relation.setParameterCount( reqspec.params.size() ); //maybe not good... anyway (would need connection to validate SQL)
		//String finalSql = SQL.getFinalSqlNoUsername(sql);
		/*if(validateParameters) {
			//SQL sqlz = null;
			try {
				//sqlz = SQL.createSQL(relation, reqspec, getUsername(currentUser), validateParameters);
				//DBObjectUtils.validateQueryParameters(relation, sqlz.getFinalSql(), conn, true);
				//DBObjectUtils.validateQueryParameters(relation, relation.getQuery(), conn, true);
				DBObjectUtils.validateQueryParameters(relation, sqlz.getFinalSql(), conn, true);
			}
			catch(SQLException e) {
				setSqlInfo(req, sqlz);
				log.warn("Error validating query: "+e);
				log.info("Error validating query: sqlz.getFinalSql()=="+sqlz.getFinalSql());
				throw e;
			}
		}*/
		
		return relation;
	}
	
	public static SQL getSelectQuery(Relation relation, RequestSpec reqspec, Constraint pk, LimitOffsetStrategy loStrategy,
			String username, Integer defaultLimit, int maxLimit, HttpServletResponse resp, boolean strictMode) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		
		SQL sql = SQL.createSQL(relation, reqspec, username);
		//log.debug("createSQL: sql:\n"+sql.getSql());
		
		// sets named parameters
		reqspec.setNamedParameters(sql);
		
		// add parameters for Query
		sql.addOriginalParameters(reqspec);
		
		filterByKey(relation, reqspec, pk, sql);
		//log.debug("filterByKey: sql:\n"+sql.getSql());

		// TODO parameters: remove reqspec.params in excess of #parametersToBind ?

		// xtra filters
		List<String> warnings = filterByXtraParams(relation, reqspec, sql);
		if(warnings!=null && warnings.size()>0 && resp!=null) {
			String warns = Utils.join(warnings, ", ");
			resp.addHeader(ResponseSpec.HEADER_WARNING_UNKNOWN_COLUMN, warns);
			if(strictMode) {
				throw new BadRequestException(warns);
			}
		}
		//log.debug("filterByXtraParams: sql:\n"+sql.getSql());
		
		applyQonTableSqlFilter(relation, sql);
		
		//XXX app-specific xtra filters, like auth filters? app should extend QueryOn & implement addXtraConstraints
		//appXtraConstraints(relation, sql, reqspec, req);
		
		//XXX: apply order or projection first? order last seems more natural...
		
		// projection (select columns) - also adds 'distinct' if requested
		sql.applyProjection(reqspec);
		
		// group by
		sql.applyGroupByOrAggregate(reqspec);

		// order by
		sql.applyOrder(reqspec);
		//log.debug("applyOrder: sql:\n"+sql.getSql());

		//limit-offset
		//how to decide strategy? default is LimitOffsetStrategy.RESULTSET_CONTROL
		//query type (table, view, query), resultsetType? (not available at this point), database type
		if(! sql.allowEncapsulation) {
			loStrategy = LimitOffsetStrategy.RESULTSET_CONTROL;
			log.debug("query '"+relation.getName()+"': allowEncapsulation == false - loStrategy = "+loStrategy);
		}
		if(reqspec.loStrategy!=null) {
			//TODO: add permission check
			loStrategy = LimitOffsetStrategy.valueOf(reqspec.loStrategy);
		}
		if(loStrategy!=LimitOffsetStrategy.RESULTSET_CONTROL) {
			log.debug("pre-LimitOffsetStrategy ["+loStrategy+"] sql:\n"+sql.getSql());
		}
		//int limit = (sql.limitMax!=null && sql.limitMax < reqspec.limit) ? sql.limitMax : reqspec.limit;
		int finalMaxLimit = maxLimit;
		if(sql.limitMax!=null) {
			finalMaxLimit = Math.min(finalMaxLimit, sql.limitMax);
		}
		//log.info("finalMaxLimit="+finalMaxLimit+" ; sql.limitMax="+sql.limitMax+" ; defaultLimit="+defaultLimit);
		int limit = getLimit(sql.limit, defaultLimit, finalMaxLimit);
		if(sql.shouldAddLimitOffset(limit, reqspec.offset) && !reqspec.isCountRequest()) {
			sql.addLimitOffset(loStrategy, limit, reqspec.offset, !reqspec.isUniqueRowRequest());
		}
		//log.debug("addLimitOffset: sql:\n"+sql.getSql());
		
		sql.applyCount(reqspec);
		
		//query finished!
		
		return sql;
		//log.info("sql:\n"+sql);
	}
	
	ResultSet pivotResultSet(final ResultSet rs, Relation relation, SQL sql, RequestSpec reqspec, HttpServletResponse resp) throws SQLException {
		boolean hasMeasures = reqspec.aggregate.size() > 0 || (reqspec.columns.size() > reqspec.oncols.size() + reqspec.onrows.size());
		int pivotFlags = reqspec.pivotflags!=null?reqspec.pivotflags:
			hasMeasures?RequestSpec.DEFAULT_PIVOTFLAGS_WITH_MEASURES:RequestSpec.DEFAULT_PIVOTFLAGS_WITHOUT_MEASURES;
		
		try {
			PivotResultSet prs = new PivotResultSet(rs, reqspec.onrows, reqspec.oncols, true, pivotFlags);
			//log.info("reqspec.onrows="+reqspec.onrows+" ;; reqspec.oncols="+reqspec.oncols);
			if(log.isDebugEnabled()) {
				String colTypes = Utils.join(DataDumpUtils.getResultSetColumnsTypes(rs.getMetaData()), ";\n\t- ");
				log.debug("PivotResultSet: cols ["+relation.getQualifiedName()+"]:\n\t- "+colTypes);
				int originalColCount = rs.getMetaData().getColumnCount();
				log.debug("PivotResultSet: rowCount: "+prs.getRowCount()+" ; colCount: "+prs.getMetaData().getColumnCount()+"; "+
						"originalRowCount: "+prs.getOriginalRowCount()+" ; originalColCount: "+originalColCount+" ; "+
						"flags: "+pivotFlags);//+" ; nonPivotKeysCount: "+prs.getNonPivotKeysCount());
			}
			if(sql.applyedLimit!=null && prs.getOriginalRowCount()==sql.applyedLimit) {
				String message = "Pivot Query data limited to "+prs.getOriginalRowCount()+" rows";
				resp.addHeader(ResponseSpec.HEADER_WARNING, message);
				log.debug(message);
			}
			return prs;
		}
		catch(RuntimeException e) {
			throw new BadRequestException(e.getMessage(), e);
		}
	}
		
	protected void doSelect(SchemaModel model, Relation relation, RequestSpec reqspec, Subject currentUser, HttpServletResponse resp, boolean validateQuery) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
		try {
			doSelect(model, relation, reqspec, currentUser, conn, resp, validateQuery);
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}
	
	/*protected void doSelect(SchemaModel model, Relation relation, RequestSpec reqspec, Subject currentUser, Connection conn, HttpServletResponse resp, boolean validateQuery) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		LimitOffsetStrategy loStrategy = LimitOffsetStrategy.getDefaultStrategy(model.getSqlDialect());
		doSelect(model, relation, reqspec, loStrategy, currentUser, conn, resp, validateQuery);
	}*/
	
	protected void doSelect(SchemaModel model, Relation relation, RequestSpec reqspec/*, LimitOffsetStrategy loStrategy*/, Subject currentUser, Connection conn, HttpServletResponse resp, boolean validateQuery) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		if(relation.getName()==null) {
			throw new BadRequestException("select: relation name must not be null");
		}
		
		String finalSql = null;
		SQL sql = null;
		try {
			
		if(log.isDebugEnabled()) {
			ConnectionUtil.showDBInfo(conn.getMetaData());
		}
		
		Constraint pk = SchemaModelUtils.getPK(relation);
		LimitOffsetStrategy loStrategy = LimitOffsetStrategy.getDefaultStrategy(model.getSqlDialect());
		boolean fullKeyDefined = fullKeyDefined(reqspec, pk);
		
		preprocessParameters(reqspec, relation, pk);
		//XXX if pivotquery, use other limit - standard limit should be used after - with LimitOffsetStrategy.RESULTSET_CONTROL
		// add reqspec.isPivotQuery()
		String syntaxId = reqspec.outputSyntax.getSyntaxId();
		Integer syntaxDefaultLimit = Utils.getPropInt(prop, PROP_DEFAULT_LIMIT+"."+syntaxId, defaultLimit);
		Integer syntaxMaxLimit = Utils.getPropInt(prop, PROP_MAX_LIMIT+"."+syntaxId, maxLimit);
		//log.debug("doSelect: ["+reqspec.outputSyntax.getSyntaxId()+"] syntaxDefaultLimit="+syntaxDefaultLimit+" ; syntaxMaxLimit="+syntaxMaxLimit);
		sql = getSelectQuery(relation, reqspec, pk, loStrategy, getUsername(currentUser), syntaxDefaultLimit, syntaxMaxLimit, resp, isStrictMode());
		finalSql = sql.getFinalSql();
		
		if(validateQuery) {
			if(relation instanceof Query) {
				String sqlWithNamedParams = sql.getSqlWithNamedParameters();
				try {
					DBObjectUtils.validateQuery((Query)relation, sqlWithNamedParams, conn, true);
				}
				catch(SQLException e) {
					log.warn("error validating query '"+relation+"': "+sqlWithNamedParams);
				}
			}
			else {
				log.warn("relation '"+relation+"' not a query: can't validate");
			}
		}
		log.debug("doSelect: sql:\n"+finalSql);
		/*
		if(reqspec.isHeadMethod()) {
			log.info("HEAD method: response body is empty"); 
			return;
		}
		*/
		
		PreparedStatement st = conn.prepareStatement(finalSql);
		//st.setFetchSize(limit+1); //XXX ?
		sql.bindParameters(st);
		
		//boolean applyLimitOffsetInResultSet = loStrategy==LimitOffsetStrategy.RESULTSET_CONTROL;
		//boolean applyLimitOffsetInResultSet = !sql.allowEncapsulation;
		boolean applyLimitOffsetInResultSet = !sql.sqlLoEncapsulated;

		/*if(applyLimitOffsetInResultSet) {
			//XXX only if (offset == 0)? or should also use ResultSet.relative(offset)?
			st.setMaxRows(sql.limit);
		}*/
		ResultSet rs = st.executeQuery();
		
		if(reqspec.isPivotedQueryRequest()) {
			rs = pivotResultSet(rs, relation, sql, reqspec, resp);
		}
		
		List<FK> fks = ModelUtils.getImportedKeys(relation, model.getForeignKeys());
		List<Constraint> uks = ModelUtils.getUKs(relation);
		
		//XXX incompatible with cache-control?
		if(Utils.getPropBool(prop, PROP_HEADERS_ADDCONTENTLOCATION, false)) {
			String contentLocation = reqspec.getCanonicalUrl(prop);
			//log.info("content-location header: "+contentLocation);
			reqspec.setAttribute(RequestSpec.ATTR_CONTENTLOCATION, contentLocation);
		}
		
		if(reqspec.isUniqueRowRequest()) {
			dumpBlob(rs, reqspec, relation.getName(), applyLimitOffsetInResultSet, resp);
		}
		else {
			Integer lim = MathUtil.minIgnoreNull(sql.limit, sql.limitMax);

			Properties sqlProps = SQL.processSqlParameterProperties(finalSql, reqspec.outputSyntax);
			if(sqlProps!=null && sqlProps.size()>0) {
				//Properties modifiedProps = new ParametrizedProperties();
				//modifiedProps.putAll(prop);
				//modifiedProps.putAll(sqlProps);
				//modifiedProps.putAll(reqspec.syntaxSpecificProperties);
				Properties modifiedProps = MiscUtils.mergeProperties(prop, sqlProps, reqspec.syntaxSpecificProperties);
				reqspec.outputSyntax.procProperties(modifiedProps);
				//log.info("["+reqspec.outputSyntax.getSyntaxId()+"] sql props: "+sqlProps);
			}
			
			dumpResultSet(rs, reqspec, relation.getSchemaName(), relation.getName(), pk!=null?pk.getUniqueColumns():null,
					fks, uks, fullKeyDefined, applyLimitOffsetInResultSet, resp, getLimit(lim, syntaxDefaultLimit, syntaxMaxLimit));
		}
		
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			boolean valid = relation.getValid()!=null ? relation.getValid() : true;
			log.warn("exception in 'doSelect'"+(!valid?" [invalid relation]":"")+": "+e+" ; sql:\n"+finalSql);
			setSqlInfo(reqspec.request, sql);
			//XXX: create new SQLException including the query string? throw BadRequestException? InternalServerException?
			//throw new InternalServerException("Exception in 'doSelect': "+e, e);
			//e.printStackTrace();
			throw e;
		}
	}
	
	protected void preprocessParameters(RequestSpec reqspec, Relation relation, Constraint pk) {}

	void doSql(SchemaModel model, Query relation, RequestSpec reqspec, Subject currentUser, Connection conn, HttpServletResponse resp) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		if(relation.getName()==null) {
			throw new BadRequestException("sql: relation name must not be null");
		}
		
		SQL sql = null;
		String finalSql = null;
		try {
			if(log.isDebugEnabled()) {
				ConnectionUtil.showDBInfo(conn.getMetaData());
			}
			
			sql = SQL.createSQL(relation, reqspec, getUsername(currentUser), false);
			String sqlWithNamedParams = sql.getSqlWithNamedParameters();
			try {
				DBObjectUtils.validateQueryParameters(relation, sqlWithNamedParams, conn, true);
			}
			catch(SQLException e) {
				log.warn("error validating query '"+relation+"': "+sqlWithNamedParams);
			}
			
			// sets named parameters
			reqspec.setNamedParameters(sql);
			
			sql.addOriginalParameters(reqspec);
			
			finalSql = sql.getFinalSql();
			log.debug("doSql: sql:\n"+finalSql);
			PreparedStatement st = conn.prepareStatement(finalSql);
			sql.bindParameters(st);
			
			boolean applyLimitOffsetInResultSet = true; //!sql.sqlLoEncapsulated;
			
			ResultSet rs = null;
			boolean hasResultSet = st.execute();
			WebUtils.addSqlWarningsAsHeaders(st.getWarnings(), resp);
			
			if(hasResultSet) {
				rs = st.getResultSet();
			}
			
			if(hasResultSet) {
				if(reqspec.isUniqueRowRequest()) {
					dumpBlob(rs, reqspec, relation.getName(), applyLimitOffsetInResultSet, resp);
				}
				else {
					Integer lim = MathUtil.minIgnoreNull(sql.limit, sql.limitMax);
					dumpResultSet(rs, reqspec, relation.getSchemaName(), relation.getName(), null,
							null, null, false, applyLimitOffsetInResultSet, resp, getLimit(lim));
				}
			}
			else {
				int updateCount = st.getUpdateCount();
				//XXX validate commit?
				if(reqspec.maxUpdates!=null && updateCount > reqspec.maxUpdates) {
					throw new BadRequestException("Update count ["+updateCount+"] greater than update-max ["+reqspec.maxUpdates+"]");
				}
				
				DBUtil.doCommit(conn);
				writeUpdateCount(reqspec, resp, updateCount, "updated");
			}
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			log.warn("exception in 'doSql': "+e+" ; sql:\n"+finalSql);
			setSqlInfo(reqspec.request, sql);
			throw e;
		}
	}
	
	/*
	 * XXX: option to select different validate strategies (drivers may validate queries differently)
	 * - current impl
	 * - no stmt.getMetaData()
	 * - run query with limit of 0 or 1? set parameters with what? null? random?
	 */
	void doValidate(Query relation, RequestSpec reqspec, Subject currentUser, boolean asQuery, Connection conn, HttpServletResponse resp) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		SQL sql = null;
		try {
			sql = SQL.createSQL(relation, reqspec, getUsername(currentUser), false);
			if(asQuery) {
				sql.applyProjection(reqspec);
			}
			//String sqlWithNamedParams = sql.getSqlWithNamedParameters();
			String initialSql = sql.getInitialSql();
			String finalSql = sql.getFinalSql();
			log.debug("doValidate[asQuery="+asQuery+"]: initialSql:\n"+initialSql);
			DBObjectUtils.validateQuery(relation, initialSql, conn, true);
			PreparedStatement stmt = conn.prepareStatement(finalSql);

			ParameterMetaData pmd = stmt.getParameterMetaData();
			int params = pmd.getParameterCount();
			List<String> paramsTypes = new ArrayList<String>();
			try {
				for(int i=1;i<=params;i++) {
					paramsTypes.add(pmd.getParameterTypeName(i));
				}
			}
			catch(SQLException e) {
				log.warn("exception: ParameterMetaData.getParameterTypeName: "+e.getMessage());
			}
			//log.info("doValidate: #params="+params+" ; types = "+paramsTypes);
			resp.setIntHeader(ResponseSpec.HEADER_VALIDATE_PARAMCOUNT, params);
			resp.setHeader(ResponseSpec.HEADER_VALIDATE_PARAMTYPES, Utils.join(paramsTypes, ","));
			//log.info("doValidate: relation.getNamedParameterNames() = "+relation.getNamedParameterNames());
			//log.info("doValidate: relation.getParameterOptionals() = "+relation.getParameterOptionals());
			resp.setHeader(ResponseSpec.HEADER_VALIDATE_NAMED_PARAMETER_NAMES, Utils.join(relation.getNamedParameterNames(), ","));
			if(relation.hasParameterOptionals()) {
				resp.setHeader(ResponseSpec.HEADER_VALIDATE_OPTIONAL_PARAMS, Utils.join(relation.getParameterOptionals(), ","));
			}
			boolean doGetMetadata = Utils.getPropBool(prop, PROP_VALIDATE_GETMETADATA, true);
			if(doGetMetadata) {
				ResultSetMetaData rsmd = stmt.getMetaData(); // needed to *really* validate query (at least on oracle)
				if(rsmd==null) {
					//String message = "can't get resultset metadata of: "+sql.getFinalSql().trim();
					String message = "getMetaData() returned null: empty/invalid query? not a 'select'? sql:\n"+finalSql.trim();
					log.warn(message);
					//throw new SQLException(message);
					//throw new BadRequestException(message);
					resp.setContentType(MIME_TEXT);
					//resp.getWriter().write("Statement successfully validated");
				}
				else {
					// dumping ResultSetMetaData as a ResultSet ;)
					ResultSet rs = new ResultSetMetadata2RsAdapter(rsmd);
					dumpResultSet(rs, reqspec, relation.getSchemaName(), relation.getName(),
							null, //pk!=null?pk.getUniqueColumns():null,
							null, null, //fks, uks,
							false, //applyLimitOffsetInResultSet,
							resp);
				}
			}
			else {
				resp.setContentType(MIME_TEXT);
				//resp.getWriter().write("Statement successfully validated");
			}
		}
		catch(SQLException e) {
			log.info("doValidate: error validating: "+e);
			setSqlInfo(reqspec.request, sql);
			//log.debug("doValidate: error validating: "+e.getMessage(), e);
			DBUtil.doRollback(conn);
			throw e;
		}
	}

	void doExplain(Query relation, RequestSpec reqspec, Subject currentUser, Connection conn, HttpServletResponse resp) throws IOException, ClassNotFoundException, SQLException, NamingException, ServletException {
		DBMSResources res = DBMSResources.instance();
		DBMSFeatures feat = res.getSpecificFeatures(conn.getMetaData());
		if(!feat.supportsExplainPlan()) {
			throw new BadRequestException("Explain plan not available for database: "+feat.getClass().getSimpleName());
		}
		SQL sql = SQL.createSQL(relation, reqspec, getUsername(currentUser));
		
		try {
			String sqlWithNamedParams = sql.getSqlWithNamedParameters();
			try {
				DBObjectUtils.validateQueryParameters(relation, sqlWithNamedParams, conn, true);
			}
			catch(SQLException e) {
				log.warn("error validating query '"+relation+"': "+sqlWithNamedParams);
			}
			
			// sets named parameters
			reqspec.setNamedParameters(sql);
			
			sql.addOriginalParameters(reqspec);

			ResultSet rs = feat.explainPlan(sql.getFinalSql(), sql.getParameterValues(), conn);
			
			dumpResultSet(rs, reqspec, relation.getSchemaName(), relation.getName(),
					null, //pk!=null?pk.getUniqueColumns():null,
					null, null, //fks, uks,
					false, //applyLimitOffsetInResultSet,
					resp);
		}
		catch(SQLException e) {
			log.info("doExplain: error explaining: "+e);
			String explainSql = feat.sqlExplainPlanQuery(sql.getFinalSql());
			if(explainSql!=null) {
				//log.info("doExplain: explainSql: "+explainSql+" - indexOf == "+explainSql.indexOf(sql.getFinalSql()));
				setSqlInfo(reqspec.request, explainSql, sql.getFinalSql());
			}
			//log.debug("doExplain: error explaining: "+e, e);
			DBUtil.doRollback(conn);
			throw e;
		}
	}
	
	/*
	 * http://docs.oracle.com/javase/6/docs/api/java/sql/CallableStatement.html
	 *  
	 * {?= call <procedure-name>[(<arg1>,<arg2>, ...)]}
	 * {call <procedure-name>[(<arg1>,<arg2>, ...)]}
	 * 
	 * The type of all OUT parameters must be registered prior to executing the stored procedure; their values are retrieved after execution via the get methods provided here.
	 * 
	 * XXX: add multipart(/form-data) return?
	 * http://stackoverflow.com/questions/4526273/what-does-enctype-multipart-form-data-mean
	 * http://stackoverflow.com/questions/4007969/application-x-www-form-urlencoded-or-multipart-form-data
	 */
	protected void doExecute(ExecutableObject eo, RequestSpec reqspec, Subject currentUser, HttpServletResponse resp) throws ClassNotFoundException, SQLException, NamingException, IOException {
		//log.info("eo: "+eo+" ; currentUser: "+currentUser.getPrincipal() + " ; remote: "+reqspec.getRemoteInfo());
		Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
		
		//XXXdone: test for Subject's permissions
		try {
		
		int pc = eo.getParams()!=null ? eo.getParams().size() : 0;
		int inParamCount = SchemaModelUtils.getNumberOfInParameters(eo.getParams());
		int outParamCount = 0;
		Object retObject = null;
		String sql = SQL.createExecuteSqlFromBody(eo, getUsername(currentUser) );
		CallableStatement stmt = null;
		int paramOffset = 1 + (eo.getType()==DBObjectType.FUNCTION?1:0);
		boolean hasResultSet = false;
		
		if((eo.getType()==DBObjectType.EXECUTABLE || eo.getType()==DBObjectType.SCRIPT)
				&& sql!=null && !sql.equals("")) {
			
			//log.debug("executing BODY: "+sql);
			stmt = conn.prepareCall(sql);
			try {
				ParameterMetaData pmd = stmt.getParameterMetaData();
				if(pc != pmd.getParameterCount()) {
					log.warn("#eo.getParams() ["+pc+"] != pmd.getParameterCount() ["+pmd.getParameterCount()+"]");
				}
			}
			catch(SQLException e) {
				log.warn("doExecute: error on getParameterMetaData() [pc="+pc+"]: "+e);
			}
			if(reqspec.params.size() < inParamCount) {
				throw new BadRequestException("Number of request parameters ["+reqspec.params.size()+"] less than number of executable's parameters [#params="+pc+" ; inParamCount="+inParamCount+"]");
			}
			int paramIndex = 0;
			for(int i=0;i<pc;i++) {
				ExecutableParameter ep = eo.getParams().get(i); 
				if(SchemaModelUtils.isInParameter(ep)) {
					Object o = reqspec.params.get(paramIndex++);
					setStatementParameter(stmt, i+1, o);
				}
				else {
					stmt.registerOutParameter(i+1, DBUtil.getSQLTypeForColumnType(ep.getDataType()));
				}
			}
		}
		else {
			sql = SQL.createExecuteSQLstr(eo);
			stmt = conn.prepareCall(sql);
			//int inParamCount = 0;
			if(reqspec.params.size() < inParamCount) {
				throw new BadRequestException("Number of request parameters ["+reqspec.params.size()+"] less than number of executable's parameters [size()="+eo.getParams().size()+" ; inParamCount="+inParamCount+"]");
			}
			for(int i=0;i<eo.getParams().size();i++) {
				ExecutableParameter ep = eo.getParams().get(i);
				if(SchemaModelUtils.isInParameter(ep)) {
					/*if(reqspec.params.size() <= i) {
						throw new BadRequestException("Number of request parameters ["+reqspec.params.size()+"] less than index of executable's parameter [i="+i+" ; inParamCount="+(inParamCount)+" ; size="+eo.getParams().size()+"]");
					}*/
					//XXX: oracle: when using IN OUT parameters, driver may require to use specific type (stmt.setDouble()) // stmt.setDouble(i+paramOffset, ...);
					setStatementParameter(stmt, i+paramOffset, reqspec.params.get(i));
					//log.info("["+i+"/"+(inParamCount+paramOffset)+"] setObject: "+reqspec.params.get(inParamCount));
					//inParamCount++;
				}
				if(SchemaModelUtils.isOutParameter(ep)) {
					stmt.registerOutParameter(i+paramOffset, DBUtil.getSQLTypeForColumnType(ep.getDataType()));
					//log.info("["+i+"/"+(outParamCount+paramOffset)+"] registerOutParameter ; type="+DBUtil.getSQLTypeForColumnType(ep.getDataType()));
					outParamCount++;
				}
				//log.info("["+i+"] param: "+ep);
			}
			if(eo.getType()==DBObjectType.FUNCTION) { // is function !?! // eo.getReturnParam()!=null
				int type = Types.VARCHAR;
				if(eo.getReturnParam()!=null) {
					type = DBUtil.getSQLTypeForColumnType(eo.getReturnParam().getDataType());
				}
				stmt.registerOutParameter(1, type);
				//log.info("[return] registerOutParameter ; type="+DBUtil.getSQLTypeForColumnType(eo.getReturnParam().getDataType()));
				outParamCount++;
			}
		}

		log.debug("sql exec: "+sql+" [executable="+eo+" ; return="+eo.getReturnParam()+" ; inParamCount="+inParamCount+" ; outParamCount="+outParamCount+"]");
		hasResultSet = stmt.execute();

		int updatecount = stmt.getUpdateCount();
		//log.debug("hasResultSet: "+hasResultSet+" ; updateCount: "+updatecount);
		if(updatecount!=-1) { 
			resp.addIntHeader(ResponseSpec.HEADER_UPDATECOUNT, updatecount);
		}

		try {
			ResultSet generatedKeys = stmt.getGeneratedKeys();
			if(generatedKeys!=null && generatedKeys.next()) {
				List<String> colVals = getGeneratedKeys(generatedKeys);
				//log.debug("getGeneratedKeys: "+colVals);
				setGeneratedKeys(reqspec, resp, colVals);
			}
			else {
				//log.debug("getGeneratedKeys: no keys");
			}
		}
		catch(SQLException e) {
			log.warn("doExecute: getGeneratedKeys: "+e.getMessage());
		}
		
		boolean gotReturn = false;
		if(eo.getType()==DBObjectType.FUNCTION) { // is function !?! // eo.getReturnParam()!=null
			retObject = stmt.getObject(1);
			pushReturnObject(reqspec, retObject);
			gotReturn = true;
		}
		if(hasResultSet && !gotReturn) {
			retObject = stmt.getResultSet();
			pushReturnObject(reqspec, retObject);
			gotReturn = true;
		}
		final boolean allowMultipleReturnObjects = allowMultipleReturnObjects();
		for(int i=0;i<pc;i++) {
			ExecutableParameter ep = eo.getParams().get(i);
			if(SchemaModelUtils.isOutParameter(ep)) {
				if(gotReturn && outParamCount>1 && !allowMultipleReturnObjects) {
					log.warn("there are "+outParamCount+" out parameter. Only the first will be returned [allowMultipleReturnObjects=="+allowMultipleReturnObjects+"]");
					resp.addHeader(ResponseSpec.HEADER_WARNING, "Execute-TooManyReturnParams ReturnCount="+outParamCount);
					break; //got first result
					//log.info("ret["+i+";"+(i+paramOffset)+"]: "+stmt.getObject(i+paramOffset));
				}
				retObject = stmt.getObject(i+paramOffset);
				pushReturnObject(reqspec, retObject);
				gotReturn = true;
			}
		}
		resp.addIntHeader(ResponseSpec.HEADER_EXECUTE_RETURNCOUNT, outParamCount);
		
		if(retObject!=null) {
			if(retObject instanceof ResultSet) {
				writeExecuteResultSetOutput(reqspec, eo, resp, (ResultSet)retObject);
			}
			else {
				setContentType(resp, MIME_TEXT);
				if(retObject instanceof Clob) {
					Clob cret = (Clob) retObject;
					//retObject = cret.getSubString(0L, (int) cret.length());
					retObject = IOUtil.readFromReader(cret.getCharacterStream());
				}
				writeExecuteOutput(reqspec, eo, resp, retObject.toString());
			}
		}
		else {
			setContentType(resp, MIME_TEXT);
			if(outParamCount==0) {
				//XXX reqspec.getExecuteWithNoReturnSuccessStatus(); //?
				writeExecuteOutput(reqspec, eo, resp, "execution successful - no return");
			}
			else {
				writeExecuteOutput(reqspec, eo, resp, "execution successful - null return");
			}
		}

		DBUtil.doCommit(conn);
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			String message = "Error executing procedure/function "+eo.getQualifiedName()+": ";
			//log.warn("doExecute: "+message+e);
			log.debug("doExecute: "+message+e.getMessage(), e);
			throw new SQLException(message+e.getMessage(), e);
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}
	
	protected boolean allowMultipleReturnObjects() {
		return false;
	}
	
	@SuppressWarnings("unchecked")
	protected List<Object> getReturnList(RequestSpec reqspec) {
		List<Object> retlist = null;
		Object rl = reqspec.getAttribute(RequestSpec.ATTR_RETURN_LIST);
		if(rl==null) {
			retlist = new ArrayList<Object>();
			reqspec.setAttribute(RequestSpec.ATTR_RETURN_LIST, retlist);
		}
		else {
			retlist = (List<Object>) rl;
		}
		return retlist;
	}
	
	protected void pushReturnObject(RequestSpec reqspec, Object o) {
		getReturnList(reqspec).add(o);
	}
	
	void setStatementParameter(PreparedStatement stmt, int pos, Object o) throws SQLException, IOException {
		if(o instanceof Part) {
			Part p = (Part) o;
			//log.debug("setStatementParameter[Part]: "+pos+" / size=="+p.getSize());
			// XXX clob?
			//String content = IOUtil.readFromReader(new InputStreamReader(p.getInputStream()));
			//stmt.setString(pos, content);
			// blob
			stmt.setBinaryStream(pos, p.getInputStream());
		}
		else {
			stmt.setObject(pos, o);
		}
	}

	protected static final List<String> statusUniqueColumns = Arrays.asList(new String[]{"schemaName", "name"});
	static final List<String> relationCommonCols =  Arrays.asList(new String[]{"relationType", "columnNames", "columnTypes", "columnRemarks", "columnGenerated", "defaultColumnNames", "valid", "constraints", "remarks", "grants"}); //, "class"
	static final List<String> executableCols =  Arrays.asList(new String[]{"type", "packageName", "qualifiedName", "parameterCount", "parameterTypes", "params", "returnParam", "valid", "remarks", "grants"});

	static final List<String> relationAndExecutableCols =  Arrays.asList(new String[]{"parameterCount", "parameterTypes", "remarks", "grants", "dbObjectType" /*"class", "type", "relationType"*/});
	
	static final List<String> tableExclusiveColumns = Arrays.asList(new String[]{"PKConstraint"});
	static final List<String> viewExclusiveColumns = Arrays.asList(new String[]{"parameterCount", "parameterTypes"});
	static final List<String> queryExclusiveColumns = Arrays.asList(new String[]{"parameterCount", "parameterTypes", "namedParameterNames", "parameterOptionals"});

	protected static final List<String> tableAllColumns;
	protected static final List<String> viewAllColumns;
	static final List<String> queryAllColumns;
	static final List<String> relationAllColumns;
	static final List<String> executableAllColumns;
	
	static {
		tableAllColumns = new ArrayList<String>(); tableAllColumns.addAll(relationCommonCols); tableAllColumns.addAll(tableExclusiveColumns);
		viewAllColumns = new ArrayList<String>(); viewAllColumns.addAll(relationCommonCols); viewAllColumns.addAll(viewExclusiveColumns);
		queryAllColumns = new ArrayList<String>(); queryAllColumns.addAll(relationCommonCols); queryAllColumns.addAll(queryExclusiveColumns);
		relationAllColumns = new ArrayList<String>(); relationAllColumns.addAll(relationCommonCols); relationAllColumns.addAll(queryExclusiveColumns);
		executableAllColumns = new ArrayList<String>(); executableAllColumns.addAll(executableCols);
	}
	
	@SuppressWarnings("resource")
	protected void doStatus(SchemaModel model, String statusTypeStr, RequestSpec reqspec, Subject currentUser, HttpServletResponse resp) throws IntrospectionException, SQLException, IOException, ServletException, ClassNotFoundException, NamingException {
		ResultSet rs = null;
		List<FK> importedFKs = null;
		List<Constraint> uks = null;
		DBObjectType statusType = DBObjectType.valueOf(statusTypeStr);
		final String objectName = statusType.desc();
		PrivilegeType privilege = PrivilegeType.SELECT;
		//XXX: filter by schemaName, name? ResultSetFilterDecorator(rs, colpositions, colvalues)?
		//log.info("doStatus: "+statusType);
		switch (statusType) {
		//XXX Relations: importedFKs = ...?
		case TABLE: {
			List<Table> list = new ArrayList<Table>(); list.addAll(model.getTables());
			rs = new ResultSetListAdapter<Table>(objectName, statusUniqueColumns, tableAllColumns, list, Table.class);
			break;
		}
		case VIEW: {
			List<View> list = new ArrayList<View>(); list.addAll(model.getViews());
			rs = new ResultSetListAdapter<View>(objectName, statusUniqueColumns, viewAllColumns, list, View.class);
			break;
		}
		case RELATION: {
			/*List<Relation> list = new ArrayList<Relation>(); list.addAll(model.getViews()); list.addAll(model.getTables());
			rs = new ResultSetListAdapter<Relation>(objectName, statusUniqueColumns, relationAllColumns, list, Relation.class);*/
			List<View> lViews = Utils.newList(model.getViews());
			//ResultSet rsQ = new ResultSetListAdapter<View>(objectName, statusUniqueColumns, queryAllColumns, lViews, Query.class);
			List<Table> lTable = Utils.newList(model.getTables());
			//ResultSet rsT = new ResultSetListAdapter<Table>(objectName, statusUniqueColumns, queryAllColumns, lTable, Table.class);
			List<Relation> lRels = QOnModelUtils.joinRelations(lViews, lTable);
			lRels.sort(new NamedDBObject.SchemaAndNameComparator());
			rs = new ResultSetListAdapter<Relation>(objectName, statusUniqueColumns, relationAllColumns, lRels, QonRelation.class);
			
			//List<ResultSet> lrs = Utils.newList(rsQ, rsT);
			//rs = new UnionResultSet(lrs);
			break;
		}
		case QUERY: {
			List<View> list = Utils.newList(model.getViews());
			rs = new ResultSetListAdapter<View>(objectName, statusUniqueColumns, queryAllColumns, list, Query.class);
			break;
		}
		case EXECUTABLE: {
			List<ExecutableObject> list = new ArrayList<ExecutableObject>(); list.addAll(model.getExecutables());
			rs = new ResultSetListAdapter<ExecutableObject>(objectName, statusUniqueColumns, executableAllColumns, list, ExecutableObject.class);
			privilege = PrivilegeType.EXECUTE;
			break;
		}
		case FK: {
			List<FK> list = new ArrayList<FK>(); list.addAll(model.getForeignKeys());
			rs = new ResultSetListAdapter<FK>(objectName, statusUniqueColumns, list, FK.class);
			break;
		}
		case ANY: {
			List<View> lViews = Utils.newList(model.getViews());
			ResultSet rsQ = new ResultSetListAdapter<View>(objectName, statusUniqueColumns, relationAndExecutableCols, lViews, Query.class);
			List<Table> lTable = Utils.newList(model.getTables());
			ResultSet rsT = new ResultSetListAdapter<Table>(objectName, statusUniqueColumns, relationAndExecutableCols, lTable, Table.class);
			List<ExecutableObject> lExec = Utils.newList(model.getExecutables());
			ResultSet rsE = new ResultSetListAdapter<ExecutableObject>(objectName, statusUniqueColumns, relationAndExecutableCols, lExec, ExecutableObject.class);
			//XXX: add FKs?
			
			List<ResultSet> lrs = Utils.newList(rsQ, rsT, rsE);
			rs = new UnionResultSet(lrs);
			//XXX: sort?
			break;
		}
		default: {
			throw new BadRequestException("unknown status object: "+statusType);
		}
		}
		
		rs = filterStatus(rs, reqspec.getParams(), currentUser, privilege);
		
		dumpResultSet(rs, reqspec, null, objectName, statusUniqueColumns, importedFKs, uks, true, resp);
		if(rs!=null) { rs.close(); }
	}
	
	protected ResultSet filterStatus(ResultSet rs, List<Object> reqspecParams, Subject currentUser, PrivilegeType privilege) throws SQLException {
		if(reqspecParams!=null && reqspecParams.size()>0) {
			rs = new ResultSetFilterDecorator(rs, Arrays.asList(new Integer[]{1,2}), MiscUtils.toStringList(reqspecParams) );
			//log.info("... add ResultSetFilterDecorator, params = "+MiscUtils.toStringList(reqspecParams));
		}
		/*
		log.info("doFilterStatusByPermission: "+doFilterStatusByPermission
				+" / doFilterStatusByQueryGrants: "+doFilterStatusByQueryGrants
				+" / "+doNotCheckGrantsPermission+": "+ShiroUtils.isPermitted(currentUser, doNotCheckGrantsPermission));
		*/
		if(doFilterStatusByPermission && currentUser!=null) {
			// filter by [(relation)Type]:SELECT|EXECUTE:[schemaName]:[name]
			rs = new ResultSetPermissionFilterDecorator(rs, currentUser, "[3]:"+privilege+":[1]:[2]");
			//log.info("... add ResultSetPermissionFilterDecorator");
		}
		if(doFilterStatusByQueryGrants && currentUser!=null && (! ShiroUtils.isPermitted(currentUser, doNotCheckGrantsPermission)) ) { // XXX: doNotCheckGrantsPermission: SELECT_ANY and/or EXECUTE_ANY ?
			rs = new ResultSetGrantsFilterDecorator(rs, ShiroUtils.getSubjectRoles(currentUser), privilege, "name", "grants");
			//log.info("... add ResultSetGrantsFilterDecorator");
		}
		return rs;
	}
	
	// TODO: get lock field from relation's metadata
	boolean tryOptimisticLock(Relation relation, RequestSpec reqspec, SQL sql) {
		String lockField = prop.getProperty("queryon.optimisticlock@"+relation.getQualifiedName()+".field");
		if(lockField==null) {
			return false;
		}
		int idx = relation.getColumnNames().indexOf(lockField);
		if(idx<0) {
			throw new BadRequestException("Lock field '"+lockField+"' not found in relation '"+relation.getQualifiedName()+"'");
		}
		
		String type = relation.getColumnTypes().get(idx);
		sql.addFilter("("+lockField+" = ? or "+lockField+" is null)");
		sql.addParameter(reqspec.optimisticLock, type);
		log.info("tryOptimisticLock: "+reqspec.optimisticLock+" ; "+type);
		
		return true;
	}
	
	void checkOptimisticLock(Relation relation, RequestSpec reqspec, Constraint pk, Connection conn) throws SQLException, IOException {
		SQL sqlLock = SQL.createSQL(relation, reqspec, null);
		preprocessParameters(reqspec, relation, pk);
		filterByKey(relation, reqspec, pk, sqlLock);
		sqlLock.addCount();
		/*
		PreparedStatement stmt = conn.prepareStatement(sqlLock.getFinalSql());
		sqlLock.bindParameters(stmt);
		log.debug("sql lock: "+sqlLock.getFinalSql());
		ResultSet rs = stmt.executeQuery();
		*/
		/*if(rs.next()) {
			log.debug("no rows updated but optimisticLock active... query without lock has rows, so probably row has been changed");
			throw new BadRequestException("Row has been changed [update-count="+count+"]", HttpServletResponse.SC_CONFLICT);
		}*/
		/*
		rs.next();
		int sqlLockCount = rs.getInt(1);
		*/
		int sqlLockCount = getUniqueRowFirstIntValue(sqlLock, conn);
		if(sqlLockCount>=1) {
			log.debug("no rows updated but optimisticLock active... query without lock has rows [#"+sqlLockCount+"], so probably row has been changed");
			throw new BadRequestException("Row has been changed", HttpServletResponse.SC_CONFLICT);
		}
	}
	
	static int getUniqueRowFirstIntValue(SQL sql, Connection conn) throws SQLException, IOException {
		PreparedStatement stmt = conn.prepareStatement(sql.getFinalSql());
		sql.bindParameters(stmt);
		log.debug("getUniqueRowFirstIntValue: sql="+sql.getFinalSql());
		ResultSet rs = stmt.executeQuery();
		rs.next();
		return rs.getInt(1);
	}

	protected void doDelete(Relation relation, RequestSpec reqspec, Subject currentUser, HttpServletResponse resp) throws ClassNotFoundException, SQLException, NamingException, IOException, ServletException {
		Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
		try {
		// roles permission
		/*Set<String> roles = ShiroUtils.getSubjectRoles(currentUser);
		List<Grant> deleteGrants = QOnModelUtils.filterGrantsByPrivilegeType(relation.getGrants(), PrivilegeType.DELETE);
		boolean hasRelationDeletePermission = QOnModelUtils.hasPermissionWithoutColumn(deleteGrants, roles)
				|| ShiroUtils.isPermitted(currentUser, ActionType.DELETE_ANY.name());
		if(!hasRelationDeletePermission) {
			log.info("delete grants: "+deleteGrants);
			throw new ForbiddenException("no delete permission on relation: "+relation.getName());
		}*/

		SQL sql = SQL.createDeleteSQL(relation, getUsername(currentUser));

		Constraint pk = SchemaModelUtils.getPK(relation);
		preprocessParameters(reqspec, relation, pk);
		filterByKey(relation, reqspec, pk, sql);

		// xtra filters
		List<String> warnings = filterByXtraParams(relation, reqspec, sql);
		//delete warnings should not be ignored...
		if(warnings!=null && warnings.size()>0) {
			String warns = Utils.join(warnings, ", ");
			throw new BadRequestException("Filter error: "+warns);
		}
		
		applyQonTableSqlFilter(relation, sql);

		//XXX optimistic lock on delete?
		//boolean willTryLock = tryOptimisticLock(relation, reqspec, sql);
		
		PreparedStatement st = conn.prepareStatement(sql.getFinalSql());
		sql.bindParameters(st);
		
		log.debug("sql delete: "+sql);
		
		int count = st.executeUpdate();
		
		if(fullKeyDefined(reqspec, pk)) {
			if(count==0) {
				//if(willTryLock) {
				//	checkOptimisticLock(relation, reqspec, pk, conn);
				//}
				throw new NotFoundException("Element not found");
			}
			if(count>1) {
				//may never occur...
				DBUtil.doRollback(conn);
				throw new InternalServerException("Full key defined but "+count+" elements deleted");
			}
		}
		//XXXdone: boundaries for # of updated (deleted) rows?
		if(reqspec.maxUpdates!=null && count > reqspec.maxUpdates) {
			throw new BadRequestException("Delete count ["+count+"] greater than update-max ["+reqspec.maxUpdates+"]");
		}
		if(reqspec.minUpdates!=null && count < reqspec.minUpdates) {
			throw new BadRequestException("Delete count ["+count+"] less than update-min ["+reqspec.minUpdates+"]");
		}
		
		//XXX: should 'onDelete' come before sql-delete? so SQL error/rollback has no influence on it?
		List<UpdatePlugin> plugins = updatePlugins.get(reqspec.modelId);
		if(plugins!=null) {
			for(UpdatePlugin up: plugins) {
				if(up.accepts(relation)) {
					//up.setProperties(prop);
					up.setConnection(conn);
					up.onDelete(relation, reqspec);
				}
			}
		}
		
		//XXXxxx ??: (heterogeneous) array to ResultSet adapter? (?!?)
		DBUtil.doCommit(conn);
		Integer status = reqspec.getDeleteSuccessStatus();
		if(status!=null) {
			resp.setStatus(status);
		}
		resp.addIntHeader(ResponseSpec.HEADER_UPDATECOUNT, count);
		if(status==null || status!=HttpServletResponse.SC_NO_CONTENT) {
			writeUpdateCount(reqspec, resp, count, "deleted");
		}
		
		}
		catch(BadRequestException e) {
			DBUtil.doRollback(conn);
			throw e;
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			throw e;
			//XXX throw new InternalServerException("SQL Error: "+e);
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}

	protected void doUpdate(Relation relation, RequestSpec reqspec, Subject currentUser, boolean isPermitted, HttpServletResponse resp) throws ClassNotFoundException, SQLException, NamingException, IOException {
		Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
		SQL sql = null;
		try {

		sql = SQL.createUpdateSQL(relation, getUsername(currentUser));
		
		Set<String> columns = new HashSet<String>();
		columns.addAll(relation.getColumnNames());

		/*
		Set<String> roles = ShiroUtils.getSubjectRoles(currentUser);
		List<Grant> updateGrants = QOnModelUtils.filterGrantsByPrivilegeType(relation.getGrants(), PrivilegeType.UPDATE);
		boolean hasRelationUpdatePermission = QOnModelUtils.hasPermissionWithoutColumn(updateGrants, roles)
				|| ShiroUtils.isPermitted(currentUser, ActionType.UPDATE_ANY.name());
		*/
		boolean hasRelationInsertPermission = isPermitted || ShiroUtils.isPermitted(currentUser, ActionType.UPDATE_ANY.name());
		
		Constraint pk = SchemaModelUtils.getPK(relation);
		preprocessParameters(reqspec, relation, pk);
		
		StringBuilder sb = new StringBuilder();
		int colsCount = 0;
		Set<String> updateCols = new HashSet<String>();
		String otype = QueryOn.getObjectType((DBIdentifiable) relation);
		
		// standart parameters
		{
		Iterator<String> cols = reqspec.updateValues.keySet().iterator();
		for(; cols.hasNext();) {
			String col = cols.next();
			if(! MiscUtils.containsIgnoreCase(columns, col)) {
				log.warn("[update] unknown column: "+col);
				throw new BadRequestException("[update] unknown column: "+col);
			}
			if(updateCols.contains(col)) {
				log.warn("doUpdate: column '"+col+"' already processed");
				continue;
			}
			updateCols.add(col);
			//TODOne: check UPDATE permission on each row, based on grants
			//if(validateUpdateColumnPermissions && !hasRelationUpdatePermission && !QOnModelUtils.hasPermissionOnColumn(updateGrants, roles, col)) {
			if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !ShiroUtils.isPermitted(currentUser, otype+":"+ActionType.UPDATE.name(), reqspec.object, col)) {
				throw new ForbiddenException("no update permission on column: "+reqspec.object+"."+col, currentUser.isAuthenticated());
			}
			//XXX date ''? timestamp '' ? http://blog.tanelpoder.com/2012/12/29/a-tip-for-lazy-oracle-users-type-less-with-ansi-date-and-timestamp-sql-syntax/
			sb.append((colsCount!=0?", ":"")+col+" = ?");
			String ctype = DBUtil.getColumnTypeFromColName(relation, col);
			sql.addParameter(reqspec.updateValues.get(col), ctype);
			colsCount++;
		}
		//log.debug("bindpars [#"+sql.bindParameterValues.size()+"][#updateValues="+reqspec.updateValues.size()+"]: "+sql.bindParameterValues);
		}
		// blobs
		{
			Iterator<String> pcols = reqspec.updatePartValues.keySet().iterator();
			while(pcols.hasNext()) {
				String col = pcols.next();
				if(! MiscUtils.containsIgnoreCase(columns, col)) {
					log.warn("[update] unknown column: "+col);
					throw new BadRequestException("[update] unknown column: "+col);
				}
				if(updateCols.contains(col)) {
					log.warn("doUpdate: blob column '"+col+"' already processed");
					continue;
				}
				updateCols.add(col);
				//TODOne: check UPDATE permission on each row, based on grants
				//if(validateUpdateColumnPermissions && !hasRelationUpdatePermission && !QOnModelUtils.hasPermissionOnColumn(updateGrants, roles, col)) {
				if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !ShiroUtils.isPermitted(currentUser, otype+":"+ActionType.UPDATE.name(), relation.getName(), col)) {
					throw new ForbiddenException("no update permission on column: "+relation.getName()+"."+col, currentUser.isAuthenticated());
				}
				//XXX date ''? timestamp '' ? http://blog.tanelpoder.com/2012/12/29/a-tip-for-lazy-oracle-users-type-less-with-ansi-date-and-timestamp-sql-syntax/
				sb.append((colsCount!=0?", ":"")+col+" = ?");
				
				int colindex = relation.getColumnNames().indexOf(col);
				String ctype = relation.getColumnTypes().get(colindex);
				
				addPartParameter(reqspec, sql, ctype, col, colindex);
				colsCount++;
			}
			//log.debug("bindpars [parts] [#"+sql.bindParameterValues.size()+"][#updatePartValues="+reqspec.updatePartValues.size()+"]: "+sql.bindParameterValues);
		}

		//log.debug("updateValues: "+reqspec.updateValues+" ; updatePartValues: "+reqspec.updatePartValues);

		if("".equals(sb.toString())) {
			throw new BadRequestException("[update] No valid columns");
		}
		sql.applyUpdate(sb.toString());

		filterByKey(relation, reqspec, pk, sql);

		// xtra filters
		List<String> warnings = filterByXtraParams(relation, reqspec, sql);
		//update warnings should not be ignored...
		if(warnings!=null && warnings.size()>0) {
			String warns = Utils.join(warnings, ", ");
			throw new BadRequestException("Filter error: "+warns);
		}

		boolean applyedSqlFilter = applyQonTableSqlFilter(relation, sql);

		//optimistic lock
		boolean willTryLock = tryOptimisticLock(relation, reqspec, sql);

		//log.info("pre-sql update: "+sql);
		
		String finalSql = sql.getFinalSql();
		PreparedStatement st = conn.prepareStatement(finalSql);
		sql.bindParameters(st);

		//log.debug("sql update: "+sql+"\nfinalSql: "+finalSql+(willTryLock?" [willTryOptimisticLock]":""));
		log.debug("sql:\n"+finalSql+(willTryLock?" [willTryOptimisticLock]":""));
		
		int count = st.executeUpdate();
		
		if(count==0 && willTryLock) {
			checkOptimisticLock(relation, reqspec, pk, conn);
		}
		
		//XXXdone: boundaries for # of updated rows?
		if(reqspec.maxUpdates!=null && count > reqspec.maxUpdates) {
			throw new BadRequestException("Update count ["+count+"] greater than update-max ["+reqspec.maxUpdates+"]");
		}
		if(reqspec.minUpdates!=null && count < reqspec.minUpdates) {
			throw new BadRequestException("Update count ["+count+"] less than update-min ["+reqspec.minUpdates+"]");
		}

		if(applyedSqlFilter) {
			// check if row is still visible...
			//select count(*) from TABLE - if selectCount != updateCount - throw error
			SQL checkSql = SQL.createSelectCountSQL(relation, getUsername(currentUser));
			filterByKey(relation, reqspec, pk, checkSql);
			filterByXtraParams(relation, reqspec, checkSql);
			@SuppressWarnings("unused")
			boolean applyedCheckSqlFilter = applyQonTableSqlFilter(relation, checkSql);
			int sqlCheckCount = getUniqueRowFirstIntValue(checkSql, conn);
			//log.debug("applyedCheckSqlFilter="+applyedCheckSqlFilter+" ; (update)count="+count+" ; sqlCheckCount="+sqlCheckCount);
			if(count != sqlCheckCount) {
				String message = "can't update sqlFilter discriminator column [updatecount = "+count+" ; checkcount = "+sqlCheckCount+"]";
				log.warn(message);
				throw new BadRequestException(message);
			}
		}
		
		//XXX add ResultSet generatedKeys = st.getGeneratedKeys(); //?
		
		//XXX plugin should be called before execute()/bindParameters()?
		List<UpdatePlugin> plugins = updatePlugins.get(reqspec.modelId);
			if(plugins!=null) {
			for(UpdatePlugin up: plugins) {
				if(up.accepts(relation)) {
					//up.setProperties(prop);
					up.setConnection(conn);
					up.onUpdate(relation, reqspec);
				}
			}
		}
		
		//XXX: (heterogeneous) array / map to ResultSet adapter?
		DBUtil.doCommit(conn);
		
		Integer status = reqspec.getUpdateSuccessStatus();
		if(status!=null) {
			resp.setStatus(status);
		}
		resp.addIntHeader(ResponseSpec.HEADER_UPDATECOUNT, count);
		if(status==null || status!=HttpServletResponse.SC_NO_CONTENT) {
			writeUpdateCount(reqspec, resp, count, "updated");
		}

		}
		catch(BadRequestException e) {
			DBUtil.doRollback(conn);
			throw e;
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			log.warn("Update error, ex="+e.getMessage()+" ; sql=\n"+sql,e); //e.printStackTrace();
			//throw new InternalServerException("SQL Error: "+e, e);
			throw e;
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}

	protected void doInsert(Relation relation, RequestSpec reqspec, String sqlDialect, Subject currentUser, boolean isPermitted, HttpServletResponse resp) throws ClassNotFoundException, SQLException, NamingException, IOException {
		Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
		try {

		Constraint pk = SchemaModelUtils.getPK(relation);
		preprocessParameters(reqspec, relation, pk);
		
		SQL sql = SQL.createInsertSQL(relation, sqlDialect, getUsername(currentUser));

		Set<String> columns = new HashSet<String>();
		columns.addAll(relation.getColumnNames());

		String[] pkcols = null;
		if(pk!=null) {
			//use url params to set PK cols values
			for(int i=0;i<pk.getUniqueColumns().size() && i<reqspec.params.size();i++) {
				String pkcol = pk.getUniqueColumns().get(i);
				if(! MiscUtils.containsIgnoreCase(columns, pkcol)) {
					String message = "unknown PK column: "+pkcol;
					log.warn(message);
					if(isStrictMode()) {
						throw new BadRequestException(message);
					}
					continue;
				}
				String pkval = String.valueOf( reqspec.params.get(i) );
				if(pkcol!=null && pkval!=null) {
					reqspec.updateValues.put(pkcol, pkval);
				}
			}
			pkcols = pk.getUniqueColumns().toArray(new String[]{});
		}
		
		/*
		Set<String> roles = ShiroUtils.getSubjectRoles(currentUser);
		List<Grant> insertGrants = QOnModelUtils.filterGrantsByPrivilegeType(relation.getGrants(), PrivilegeType.INSERT);
		boolean hasRelationInsertPermission = QOnModelUtils.hasPermissionWithoutColumn(insertGrants, roles)
				|| ShiroUtils.isPermitted(currentUser, ActionType.INSERT_ANY.name());
		*/
		boolean hasRelationInsertPermission = isPermitted || ShiroUtils.isPermitted(currentUser, ActionType.INSERT_ANY.name());
		
		List<String> colsToInsert = new ArrayList<>();
		List<String> colTypesToInsert = new ArrayList<>();
		//StringBuilder sbCols = new StringBuilder();
		//StringBuilder sbVals = new StringBuilder();
		//int colsCount = 0;
		Set<String> updateCols = new HashSet<String>();
		{
			Iterator<Map.Entry<String, String>> cols = reqspec.updateValues.entrySet().iterator();
			String otype = QueryOn.getObjectType((DBIdentifiable) relation);
			
		for(; cols.hasNext();) {
				Map.Entry<String, String> colmap = cols.next();
				String col = colmap.getKey();
				if(! MiscUtils.containsIgnoreCase(columns, col)) {
				log.warn("doInsert: unknown 'value' column: "+col); //+" ; cols: "+columns);
				throw new BadRequestException("[insert] unknown column: "+col);
			}
				if(updateCols.contains(col)) {
					log.warn("doInsert: column '"+col+"' already processed");
					continue;
				}
				updateCols.add(col);
			//if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !QOnModelUtils.hasPermissionOnColumn(insertGrants, roles, col)) {
			if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !ShiroUtils.isPermitted(currentUser, otype+":"+ActionType.INSERT.name(), reqspec.object, col)) {
				//log.warn("user: "+currentUser+" ; principal: "+currentUser.getPrincipal()+" ; roles: "+roles);
				throw new ForbiddenException("no insert permission on column: "+reqspec.object+"."+col, currentUser.isAuthenticated());
			}
			//XXX timestamp '' ?
			colsToInsert.add(col);
			//sbCols.append((colsCount!=0?", ":"")+col);
			//sbVals.append((colsCount!=0?", ":"")+"?");
			String ctype = DBUtil.getColumnTypeFromColName(relation, col);
			//log.debug("col: "+col+" ; ctype: "+ctype);
			colTypesToInsert.add(ctype);
			sql.addParameter(colmap.getValue(), ctype);
			//colsCount++;
		}
		}

		// blobs
		{
			Iterator<String> pcols = reqspec.updatePartValues.keySet().iterator();
			while(pcols.hasNext()) {
				String pcol = pcols.next();
				if(! MiscUtils.containsIgnoreCase(columns, pcol)) {
					log.warn("unknown 'value' column: "+pcol);
					throw new BadRequestException("[insert] unknown column: "+pcol);
				}
				if(updateCols.contains(pcol)) {
					log.warn("doInsert: blob column '"+pcol+"' already processed");
					continue;
				}
				updateCols.add(pcol);
				
				//if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !QOnModelUtils.hasPermissionOnColumn(insertGrants, roles, pcol)) {
				if(validateUpdateColumnPermissions && !hasRelationInsertPermission && !ShiroUtils.isPermitted(currentUser, ActionType.INSERT.name(), relation.getName(), pcol)) {
					throw new ForbiddenException("no insert permission on column: "+relation.getName()+"."+pcol, currentUser.isAuthenticated());
				}
				int colindex = MiscUtils.indexOfIgnoreCase(relation.getColumnNames(), pcol);
				if(colindex>=0) {
					colsToInsert.add(pcol);
					//sbCols.append((colsCount!=0?", ":"")+pcol);
					//sbVals.append((colsCount!=0?", ":"")+"?");
					
					String ctype = relation.getColumnTypes().get(colindex);
					colTypesToInsert.add(ctype);
					addPartParameter(reqspec, sql, ctype, pcol, colindex);
					//colsCount++;
				}
				else {
					String msg = "column "+pcol+" not found on relation "+relation;
					log.warn(msg);
					throw new BadRequestException(msg);
				}
			}
		}
		
		// XXX: applyQonTableSqlFilter(relation, sql);

		//if("".equals(sbCols.toString())) {
		if(colsToInsert.size()==0) {
			throw new BadRequestException("[insert] No valid columns");
		}
		List<Integer> colSizesToInsert = new ArrayList<>();
		for(String col: colsToInsert) {
			Integer size = DBUtil.getColumnSizeFromColName(relation, col);
			colSizesToInsert.add(size);
		}
		//sql.applyInsert(sbCols.toString(), sbVals.toString());
		sql.applyInsert(relation.getColumnNames(), colsToInsert, colTypesToInsert, colSizesToInsert);

		applyQonTableSqlFilter(relation, sql);

		//log.debug("insert: sql=\n" + sql + (pkcols!=null?" [pkcols="+Arrays.asList(pkcols)+"]":"") );
		//log.debug("insert: sqlFinal=\n" + sql.getFinalSql() );

		PreparedStatement st = pkcols!=null? 
			//conn.prepareStatement(sql.getFinalSql(), pkcols): // use pkcols in 'conn.prepareStatement'?
			conn.prepareStatement(sql.getFinalSql(), Statement.RETURN_GENERATED_KEYS):
			conn.prepareStatement(sql.getFinalSql());
		sql.bindParameters(st);
		
		int count = st.executeUpdate();
		
		//XXXdone: boundaries for # of updated (inserted) rows?
		if(reqspec.maxUpdates!=null && count > reqspec.maxUpdates) {
			throw new BadRequestException("Insert count ["+count+"] greater than update-max ["+reqspec.maxUpdates+"]");
		}
		if(reqspec.minUpdates!=null && count < reqspec.minUpdates) {
			throw new BadRequestException("Insert count ["+count+"] less than update-min ["+reqspec.minUpdates+"]");
		}
		
		// http://stackoverflow.com/questions/1915166/how-to-get-the-insert-id-in-jdbc
		try {
			ResultSet generatedKeys = st.getGeneratedKeys();
			if(generatedKeys!=null && generatedKeys.next()) {
				List<String> colVals = getGeneratedKeys(generatedKeys);
				setGeneratedKeys(reqspec, resp, colVals);
			}
		}
		catch(SQLException e) {
			log.warn("doInsert: getGeneratedKeys: "+e.getMessage());
		}
		
		List<UpdatePlugin> plugins = updatePlugins.get(reqspec.modelId);
			if(plugins!=null) {
			for(UpdatePlugin up: plugins) {
				if(up.accepts(relation)) {
					//up.setProperties(prop);
					up.setConnection(conn);
					up.onInsert(relation, reqspec);
				}
			}
		}
		
		//XXX: (heterogeneous) array / map to ResultSet adapter?
		DBUtil.doCommit(conn);
		setResponseStatus(resp, HttpServletResponse.SC_CREATED);
		setHeadersFromRequestAttributes(reqspec, resp);
		writeUpdateCount(reqspec, resp, count, "inserted");
		
		}
		catch(BadRequestException e) {
			DBUtil.doRollback(conn);
			throw e;
		}
		catch(SQLException e) {
			DBUtil.doRollback(conn);
			log.debug("doInsert: SQLException: "+e, e);
			//throw new InternalServerException("SQL Error: "+e, e);
			throw e;
		}
		finally {
			ConnectionUtil.closeConnection(conn);
		}
	}
	
	protected void setResponseStatus(HttpServletResponse resp, int status) {
		resp.setStatus(status);
	}
	
	protected void setContentType(HttpServletResponse resp, String type) {
		resp.setContentType(type);
	}
	
	protected void setGeneratedKeys(RequestSpec reqspec, HttpServletResponse resp, List<String> generatedKey) {
		resp.setHeader(ResponseSpec.HEADER_RELATION_UK_VALUES, Utils.join(generatedKey, ", "));
	}
	
	protected void setHeadersFromRequestAttributes(RequestSpec reqspec, HttpServletResponse resp) {
		for(String header: HEADERS_FROM_REQUEST_ATTRIBUTES) {
			Object val = reqspec.getAttribute(header);
			if(val!=null) {
				resp.setHeader(header, String.valueOf(val));
			}
		}
	}
	
	protected void writeUpdateCount(RequestSpec reqspec, HttpServletResponse resp, int count, String action) throws IOException {
		resp.setContentType(MIME_TEXT);
		WebUtils.setResponseUtf8(resp);
		resp.getWriter().write(count+" "+(count>1?"rows":"row")+" "+action);
	}

	protected void writeExecuteOutput(RequestSpec reqspec, ExecutableObject eo, HttpServletResponse resp, String value) throws IOException {
		WebUtils.setResponseUtf8(resp);
		resp.getWriter().write(value);
	}

	/*
	protected void writeMessage(RequestSpec reqspec, HttpServletResponse resp, String message) throws IOException {
		resp.setContentType(MIME_TEXT);
		resp.getWriter().write(message);
	}
	*/

	protected void writeExecuteResultSetOutput(RequestSpec reqspec, ExecutableObject eo, HttpServletResponse resp, ResultSet value) throws IOException, SQLException {
		dumpResultSet(value, reqspec, null, reqspec.object, null, null, null, true, resp);
	}
	
	void addPartParameter(RequestSpec reqspec, SQL sql, String ctype, String col, int colindex) throws IOException {
		boolean isBinary = DBUtil.BLOB_COL_TYPES_LIST.contains(ctype.toUpperCase());
		if(isBinary) {
			sql.addParameter(reqspec.updatePartValues.get(col).getInputStream());
		}
		else {
			//log.info("addPartParameter: xSetRequestUtf8="+xSetRequestUtf8);
			/*if(xSetRequestUtf8) {
				sql.bindParameterValues.add(new InputStreamReader( reqspec.updatePartValues.get(col).getInputStream(), UTF8 ));
				//log.info("1.addPartParameter: xSetRequestUtf8="+xSetRequestUtf8);
			}
			else {*/
				sql.addParameter(new InputStreamReader( reqspec.updatePartValues.get(col).getInputStream(), UTF8 ));
				//log.info("2.addPartParameter: xSetRequestUtf8="+xSetRequestUtf8);
			//}
		}
		log.debug("col["+colindex+"] "+col+": "+ctype+" [isBinary="+isBinary+"]");
	}
	
	void doManage(SchemaModel model, RequestSpec reqspec, Subject currentUser, HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException, ClassNotFoundException, SQLException, NamingException {
		//TODO: only reloads model for now...
		// - reload-config, reload-model, rerun-processors
		
		if(reqspec.params.size()<1) {
			throw new BadRequestException("parameters needed");
		}
		
		resp.setContentType(MIME_TEXT);
		WebUtils.setResponseUtf8(resp);
		//log.info("doManage: params: "+reqspec.params);
		
		String action = String.valueOf( reqspec.params.get(0) );
		String permission = ActionType.MANAGE.objectType()+":"+action;
		String subaction = null;
		if(reqspec.params.size()>1) {
			subaction = String.valueOf( reqspec.params.get(1) );
			permission += ":"+subaction;
		}
		
		ShiroUtils.checkPermission(currentUser, permission);

		if(QOnManage.ACTION_RELOAD.equals(action)) {
			doInit(getServletContext());
			resp.getWriter().write("queryon config reloaded");
			return;
		}
		
		// XXX reload-auth-info - reload shiro config -- how to know if user has permission? how to reload?
		
		/*
		 * validate? diff? - generate diff script between (memory) model & database
		 * for each table, grab table's metadata from database & compare
		 */
		if(QOnManage.ACTION_DIFF.equals(action)) {
			if(subaction==null) {
				throw new BadRequestException("subaction must not be null [action="+action+"; modelId="+reqspec.getModelId()+"]");
			}
			if(!QOnManage.isSubactionValid(subaction)) {
				throw new BadRequestException("unknown subaction '"+subaction+"' [action="+action+"; modelId="+reqspec.getModelId()+"]");
			}

			if(model==null) {
				throw new InternalServerException("null model [modelId="+reqspec.getModelId()+"]");
			}

			Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
			QOnManage qm = new QOnManage();
			boolean applyDiff = QOnManage.DIFF_SUBACTION_APPLY.equals(subaction);
			try {
				qm.diffModel(model, conn, applyDiff, resp);
			}
			catch(Exception e) {
				log.warn("Error diffing model: "+e.getMessage(), e);
				throw new InternalServerException("Error diffing model: "+e.getMessage(), e);
			}
			finally {
				ConnectionUtil.closeConnection(conn);
			}
			return;
		}
		
		throw new BadRequestException("unknown action: "+action);
	}

	void doPluginAction(SchemaModel model, RequestSpec reqspec, Subject currentUser, HttpServletResponse resp) throws ServletException, IOException, ClassNotFoundException, SQLException, NamingException {
		if(reqspec.params.size()<1) {
			throw new BadRequestException("parameters needed");
		}
		
		//log.info("doPluginAction: method: "+reqspec.getMethod()+" ; params: "+reqspec.params);
		String pluginParam = String.valueOf( reqspec.params.get(0) );
		List<UpdatePlugin> plugins = updatePlugins.get(reqspec.modelId);
		boolean executed = false;
		if(plugins!=null) {
			for(UpdatePlugin up: plugins) {
				String pluginClass = up.getClass().getSimpleName();
				if(pluginParam.equals(pluginClass)) {
					String pluginAction = (reqspec.params.size()>1) ? String.valueOf( reqspec.params.get(1) ) : null;
					ShiroUtils.checkPermission(currentUser, ActionType.PLUGIN_ACTION.objectType()+":"+pluginParam+
						(pluginAction!=null ? ":" + pluginAction : "") );
					Connection conn = DBUtil.initDBConn(prop, reqspec.modelId);
					try {
						up.setConnection(conn);
						up.executePluginAction(reqspec, resp);
						executed = true;
					}
					catch(RuntimeException e) {
						log.warn("doPluginAction: Error: "+e);
						throw new BadRequestException("Plugin action error: "+e.getMessage(), e);
					}
					finally {
						ConnectionUtil.closeConnection(conn);
					}
				}
			}
		}

		if(!executed) {
			throw new NotFoundException("Unknown plugin '"+pluginParam+"'");
		}
	}

	protected void postService(SchemaModel model, RequestSpec reqspec, HttpServletRequest req, HttpServletResponse resp) {
	}
	
	protected static boolean fullKeyDefined(RequestSpec reqspec, Constraint pk) {
		if(pk==null) {
			return false;
		}
		//log.info("#cols: pk="+pk.getUniqueColumns().size()+" ; keyValues="+reqspec.keyValues.size()+", params="+reqspec.params.size());
		int paramsCount = reqspec.keyValues.size() + reqspec.params.size();
		return pk.getUniqueColumns().size() <= paramsCount;
	}
	
	List<String> getGeneratedKeys(ResultSet generatedKeys) throws SQLException {
		int colCount = generatedKeys.getMetaData().getColumnCount();
		List<String> colVals = new ArrayList<String>();
		for(int i=0;i<colCount;i++) {
			colVals.add(generatedKeys.getString(i+1));
		}
		return colVals;
	}
	
	protected static void filterByKey(Relation relation, RequestSpec reqspec, Constraint pk, SQL sql) {
		String filter = "";
		// TODOxxx: what if parameters already defined in query?
		if(reqspec.keyValues.size()>0 && reqspec.params.size()>0) {
			log.warn("filterByKey: both keyValues "+reqspec.keyValues+" and params "+reqspec.params+" defined - should be only one");
		}
		int paramsCount = reqspec.keyValues.size() + reqspec.params.size();
		//log.info("filterByKey: "+reqspec.keyValues+" / "+reqspec.params);
		if(paramsCount>0) {
			if(SchemaModelUtils.hasParameters(relation)) {
				ParametrizedDBObject pobject = (ParametrizedDBObject) relation;
				// query parameters already added in 'addOriginalParameters()'
				if(pobject.getParameterCount() > paramsCount) {
					log.warn("#"+paramsCount+" parameters defined "+reqspec.params+"/"+reqspec.keyValues+
							" but query '"+relation.getName()+"' expects more ["+pobject.getParameterCount()+"] parameters");
				}
				else if(pobject.getParameterCount() < paramsCount) {
					log.warn("#"+paramsCount+" parameters defined "+reqspec.params+"/"+reqspec.keyValues+
							" but query '"+relation.getName()+"' expects less ["+pobject.getParameterCount()+"] parameters");
				}
			}
			else if(pk==null) {
				log.warn("filter params defined "+reqspec.params+" but table '"+relation.getName()+"' has no PK or UNIQUE constraint");
			}
			else {
				List<Object> allParams = new ArrayList<Object>();
				allParams.addAll(getValuesOrderedByPkCols(reqspec.keyValues, pk.getUniqueColumns()));
				allParams.addAll(reqspec.params);
				
				if(allParams.size()>pk.getUniqueColumns().size()) {
					log.warn("parameter count [#"+allParams.size()+"] bigger than pk size [#"+pk.getUniqueColumns().size()+"]");
					log.debug("parameters: "+allParams);
					//XXX throw BadRequest ?
				}
				for(int i=0;i<pk.getUniqueColumns().size();i++) {
					if(allParams.size()<=i) { break; }
					//String s = reqspec.params.get(i);
					String column = pk.getUniqueColumns().get(i);
					filter += (i!=0?" and ":"")+SQL.sqlIdDecorator.get(column)+" = ?";
					sql.addParameter(allParams.get(i), DBUtil.getColumnTypeFromColName(relation, column));
					logFilter.debug("filterByKey: value["+i+"]="+allParams.get(i));
				}
			}
		}
		//logFilter.debug("filterByKey: filter: ["+filter+"]");
		sql.addFilter(filter);
	}
	
	static List<Object> getValuesOrderedByPkCols(Map<String, String> keyValues, List<String> pkCols) {
		if(pkCols==null || pkCols.size()==0) { return null; }
		List<Object> ret = new ArrayList<Object>();
		if(pkCols.size()==1) {
			Collection<String> vals = keyValues.values();
			if(vals.size()>0) {
				String v = vals.iterator().next();
				//log.debug("size==1 ; v: "+v);
				ret.add(v);
			}
		}
		else {
			for(String col: pkCols) {
				if(keyValues.containsKey(col)) {
					String v = keyValues.get(col);
					//log.debug("c: "+col+" ; v: "+v);
					ret.add(v);
				}
			}
		}
		//log.debug("#pkCols = "+pkCols.size()+" ; #keyValues = "+keyValues.size()+" ; #values = "+ret.size());
		return ret;
	}
	
	/**
	 * @param relation
	 * @param reqspec
	 * @param sql
	 * @return List of warnings (filter columns not found) 
	 */
	static List<String> filterByXtraParams(Relation relation, RequestSpec reqspec, SQL sql) {
		// TODO parameters: remove reqspec.params in excess of #parametersToBind ?
		
		List<String> colNames = relation.getColumnNames();
		List<String> colTypes = relation.getColumnTypes();
		String relationName = relation.getName();
		
		final List<String> warnings = new ArrayList<String>();
		
		if(colNames!=null) {
			Set<String> columns = new HashSet<String>();
			columns.addAll(colNames);

			//XXXdone bind parameters with column type: only 'addUniqueFilter' & 'addMultiFilterSubexpression'
			
			// boolean filters
			addBooleanFilter(reqspec.filterNull, columns, sql, "is null", relationName, warnings);
			addBooleanFilter(reqspec.filterNotNull, columns, sql, "is not null", relationName, warnings);
			
			// uni-valued filters
			addUniqueFilter(reqspec.filterEquals, colNames, colTypes, sql, "=", relationName, warnings);
			addUniqueFilter(reqspec.filterNotEquals, colNames, colTypes, sql, "<>", relationName, warnings); //XXXxx should be multi-valued? nah, there is already a 'not in'
			addUniqueFilter(reqspec.filterGreaterThan, colNames, colTypes, sql, ">", relationName, warnings);
			addUniqueFilter(reqspec.filterGreaterOrEqual, colNames, colTypes, sql, ">=", relationName, warnings);
			addUniqueFilter(reqspec.filterLessThan, colNames, colTypes, sql, "<", relationName, warnings);
			addUniqueFilter(reqspec.filterLessOrEqual, colNames, colTypes, sql, "<=", relationName, warnings);

			// multi-valued filters
			addMultiFilter(reqspec.filterLike, columns, sql, "like ?", relationName, warnings);
			addMultiFilter(reqspec.filterNotLike, columns, sql, "not like ?", relationName, warnings);

			// multi-valued with subexpression filters
			addMultiFilterSubexpression(reqspec.filterIn, colNames, colTypes, sql, "in", relationName, warnings);
			addMultiFilterSubexpression(reqspec.filterNotIn, colNames, colTypes, sql, "not in", relationName, warnings);
		}
		else {
			Map<String, Map<String, ? extends Object>> mapFilters = reqspec.getMapFilters();
			for(Map.Entry<String, Map<String, ? extends Object>> e: mapFilters.entrySet()) {
				if(e.getValue().size()>0) {
					String message = "can't set '"+e.getKey()+"' filter: relation '"+relation.getName()+"' has no columns specified";
					log.warn(message);
					warnings.add(message);
				}
			}

			Map<String, Set<String>> setFilters = reqspec.getSetFilters();
			for(Map.Entry<String, Set<String>> e: setFilters.entrySet()) {
				if(e.getValue().size()>0) {
					String message = "can't set '"+e.getKey()+"' filter: relation '"+relation.getName()+"' has no columns specified";
					log.warn(message);
					warnings.add(message);
				}
			}
		}
		
		return warnings;
	}
	
	static void addUniqueFilter(final Map<String, String> valueMap, List<String> colNames, List<String> colTypes, SQL sql, String compareSymbol, String relationName, List<String> warnings) {
		for(String col: valueMap.keySet()) {
			if(!validateFilterColumnNames || colNames.contains(col)) {
				int idx = colNames.indexOf(col);
				sql.addParameter( valueMap.get(col), idx>=0?colTypes.get(idx):null );
				sql.addFilter(SQL.sqlIdDecorator.get(col)+" "+compareSymbol+" ?");
				logFilter.debug("addUniqueFilter: values="+valueMap.get(col));
			}
			else {
				log.warn("unknown filter column: "+col+" [relation="+relationName+"]");
				warnings.add("unknown filter column: "+col);
			}
		}
	}
	
	/*
	 * add colTypes? maybe not: just strings are used in 'like' & 'not like'
	 */
	static void addMultiFilter(final Map<String, String[]> valueMap, Set<String> columns, SQL sql, String compareExpression, String relationName, List<String> warnings) {
		for(String col: valueMap.keySet()) {
			if(!validateFilterColumnNames || columns.contains(col)) {
				String[] values = valueMap.get(col);
				for(int i=0;i<values.length;i++) {
					sql.addParameter(values[i]);
					sql.addFilter(SQL.sqlIdDecorator.get(col)+" "+compareExpression); //" like ?"
				}
				logFilter.debug("addMultiFilter: values="+Arrays.asList(values));
			}
			else {
				log.warn("unknown filter column: "+col+" [relation="+relationName+"]");
				warnings.add("unknown filter column: "+col);
			}
		}
	}

	static void addMultiFilterSubexpression(final Map<String, String[]> valueMap, List<String> colNames, List<String> colTypes, SQL sql, String compareExpression, String relationName, List<String> warnings) {
		for(String col: valueMap.keySet()) {
			if(!validateFilterColumnNames || colNames.contains(col)) {
				int idx = colNames.indexOf(col);
				String ctype = idx>=0?colTypes.get(idx):null;
				StringBuilder sb = new StringBuilder();
				sb.append(SQL.sqlIdDecorator.get(col)+" "+compareExpression+" (");
				String[] values = valueMap.get(col);
				for(int i=0;i<values.length;i++) {
					String value = values[i];
					sb.append((i>0?", ":"")+"?");
					sql.addParameter(value, ctype);
				}
				sb.append(")");
				sql.addFilter(sb.toString());
				logFilter.debug("addMultiFilterSubexpression: values="+Arrays.asList(values));
			}
			else {
				log.warn("unknown filter column: "+col+" [relation="+relationName+"]");
				warnings.add("unknown filter column: "+col);
			}
		}
	}
	
	static void addBooleanFilter(final Set<String> valueSet, Set<String> columns, SQL sql, String compareSymbol, String relationName, List<String> warnings) {
		for(String col: valueSet) {
			if(!validateFilterColumnNames || columns.contains(col)) {
				sql.addFilter(SQL.sqlIdDecorator.get(col)+" "+compareSymbol);
				logFilter.debug("addBooleanFilter: value="+col+" ; symbol="+compareSymbol);
			}
			else {
				log.warn("unknown filter column: "+col+" [relation="+relationName+"]");
				warnings.add("unknown filter column: "+col);
			}
		}
	}
	
	static boolean applyQonTableSqlFilter(Relation relation, SQL sql) {
		//log.debug("applyQonTableSqlFilter: relation: "+relation+" / "+relation.getClass());
		if(relation instanceof QonTable) {
			QonTable qt = (QonTable) relation;
			if(qt.hasSqlFilter()) {
				//log.debug("applyQonTableSqlFilter: filter: "+qt.getSqlFilter());
				sql.addFilter(qt.getSqlFilter());
				return true;
			}
		}
		return false;
	}
	
	protected void dumpResultSet(ResultSet rs, RequestSpec reqspec, String schemaName, String queryName, 
			List<String> uniqueColumns, List<FK> importedFKs, List<Constraint> UKs,
			boolean mayApplyLimitOffset, HttpServletResponse resp) 
			throws SQLException, IOException {
		dumpResultSet(rs, reqspec, schemaName, queryName, uniqueColumns, importedFKs, UKs, false, mayApplyLimitOffset, resp, getLimit(reqspec.limit));
	}
	
	//@SuppressWarnings("deprecation")
	void dumpResultSet(ResultSet rs, RequestSpec reqspec, String schemaName, String queryName, 
			List<String> uniqueColumns, List<FK> importedFKs, List<Constraint> UKs, boolean fullKeyDefined,
			boolean mayApplyLimitOffset, HttpServletResponse resp, int limit) 
			throws SQLException, IOException {
		if(mayApplyLimitOffset) {
			//log.info("mayApplyLimitOffset: "+limit+"/"+reqspec.offset);
			rs = new ResultSetLimitOffsetDecorator(rs, limit+1, reqspec.offset);
		}
		DumpSyntaxInt ds = reqspec.outputSyntax;
		ResultSetMetaData rsmd = null;
		try {
			rsmd = rs.getMetaData();
		}
		catch(SQLException e) {
			log.warn("ResultSet has no metadata? Ex: "+e);
			log.debug("ResultSet has no metadata? Ex: "+e, e);
			String message = "ResultSet has no metadata [Ex: "+e.toString().trim()+"]";
			resp.addHeader(ResponseSpec.HEADER_WARNING, message);
			//writeMessage(reqspec, resp, message);
			return;
		}

		if(ds instanceof DumpSyntaxBuilder) {
			ds = ((DumpSyntaxBuilder) ds).build(schemaName, queryName, uniqueColumns, rsmd);
		}
		else {
			log.warn("syntax '"+ds.getSyntaxId()+"' isn't a DumpSyntaxBuilder");
			ds.initDump(schemaName, queryName, uniqueColumns, rsmd);
		}

		if(ds.usesImportedFKs()) {
			ds.setImportedFKs(importedFKs);
		}
		if(ds.usesAllUKs()) {
			ds.setAllUKs(UKs);
		}
		if(fullKeyDefined) {
			ds.setUniqueRow(true);
		}

		log.debug("dump columns ["+queryName+"]:\n\t"+Utils.join(DataDumpUtils.getResultSetColumnsTypes(rs.getMetaData()), ";\n\t"));
		
		if(ds instanceof WebSyntax) {
			WebSyntax ws = (WebSyntax) ds;
			ws.setLimit(limit);
			ws.setOffset(reqspec.offset);
			ws.setBaseHref(getBaseHref(reqspec.request));
		}
		
		resp.setContentType(ds.getMimeType());
		//resp.addHeader(ResponseSpec.HEADER_CONTENT_TYPE, ds.getMimeType());
		//XXX download? http://stackoverflow.com/questions/398237/how-to-use-the-csv-mime-type
		//resp.addHeader("Content-disposition", "attachment;filename="+table.name+"."+ds.getDefaultFileExtension());
		String contentLocation = (String) reqspec.getAttribute(RequestSpec.ATTR_CONTENTLOCATION);
		if(contentLocation!=null) {
			//log.debug(ResponseSpec.HEADER_CONTENT_LOCATION+": "+contentLocation);
			resp.addHeader(ResponseSpec.HEADER_CONTENT_LOCATION, contentLocation);
		}
		//log.debug("dumpResultSet:: "+reqspec.limit+", "+defaultLimit+", "+maxLimit);
		resp.addHeader(ResponseSpec.HEADER_RESULTSET_LIMIT, String.valueOf(limit));
		
		if(reqspec.isHeadMethod()) {
			//XXX: HEAD & Content-Length: https://stackoverflow.com/a/18925736/616413
			log.debug("HEAD method: response body is empty");
			return;
		}
		
		OutputStream os = null;
		int count = 0;
		boolean hasNext = false;
		if(ds.acceptsOutputStream()) {
			//resp.setContentType("application/octet-stream");
			os = resp.getOutputStream();
			//log.info("outputstream: class="+os.getClass().getName());
			//os = new OutputStreamDebugger(resp.getOutputStream());
			/*
			String fosPath = System.getProperty("java.io.tmpdir")+File.separator+
					"debug_"+queryName+"."+ds.getDefaultFileExtension();
			log.info("dumpResultSet: output-path: "+fosPath);
			os = new java.io.FileOutputStream(fosPath);
			*/

			ds.dumpHeader(os);
			hasNext = ds.isFetcherSyntax()?true:rs.next();
			while(hasNext && count < limit) {
				ds.dumpRow(rs, count, os);
				count++;
				hasNext = rs.next();
			}
		}
		else {
			WebUtils.setResponseUtf8(resp);
			ds.dumpHeader(resp.getWriter());
			hasNext = ds.isFetcherSyntax()?true:rs.next();
			while(hasNext && count < limit) {
				//log.info("rs count:: "+ rs.getMetaData().getColumnCount());
				ds.dumpRow(rs, count, resp.getWriter());
				count++;
				hasNext = rs.next();
			}
		}
		
		boolean hasMoreRows = hasNext;
		
		if(count==0) {
			// rfc2616-sec10.html : 10.2.5 204 No Content
			//https://benramsey.com/blog/2008/05/http-status-204-no-content-and-205-reset-content/
			//resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
			//resp.addIntHeader("X-ResultSet-Count", count);
			if(reqspec.offset > 0) {
				resp.addHeader(ResponseSpec.HEADER_WARNING, "No rows returned but offset ["+reqspec.offset+"] > 0");
			}
		}
		if(ds.acceptsOutputStream()) {
			ds.dumpFooter(count, hasMoreRows, os);
		}
		else {
			ds.dumpFooter(count, hasMoreRows, resp.getWriter());
		}
	}
	
	void dumpBlob(ResultSet rs, RequestSpec reqspec, String queryName,
			boolean mayApplyLimitOffset, HttpServletResponse resp) 
			throws SQLException, IOException {
		if(mayApplyLimitOffset) {
			rs = new ResultSetLimitOffsetDecorator(rs, getLimit(reqspec.limit), reqspec.offset);
		}
		
		ResultSetMetaData rsmd = rs.getMetaData();
		/*if(rsmd.getColumnCount()!=1) {
			throw new BadRequestException("ResultSet has more than 1 column ["+queryName+"; #="+rsmd.getColumnCount()+"]");
		}*/
		List<String> cols = DataDumpUtils.getColumnNames(rsmd);
		int colIndex = cols.indexOf(reqspec.uniValueCol);
		if(colIndex==-1) {
			throw new BadRequestException("Data column '"+reqspec.uniValueCol+"' not found");
		}

		String mimeType = MIME_TEXT;
		//XXXdone: get mimetype from column type (BLOB=application/octet-stream, CLOB=text/plain, ...) ? http://www.rfc-editor.org/rfc/rfc2046.txt
		List<Class<?>> types = DataDumpUtils.getColumnTypes(rsmd);
		Class<?> colType = types.get(colIndex);
		if(Blob.class.equals( colType )) {
			mimeType = ResponseSpec.MIME_TYPE_OCTET_SREAM; //"application/octet-stream";
		}
		
		String filename = null;
		
		if(reqspec.uniValueMimetypeCol!=null && !cols.contains(reqspec.uniValueMimetypeCol)) {
			throw new BadRequestException("Type column '"+reqspec.uniValueMimetypeCol+"' not found");
		}
		if(reqspec.uniValueMimetype!=null) {
			mimeType = reqspec.uniValueMimetype;
		}
		//mimeType = reqspec.outputSyntax.getMimeType();
		
		if(reqspec.uniValueFilenameCol!=null && !cols.contains(reqspec.uniValueFilenameCol)) {
			throw new BadRequestException("Filename column '"+reqspec.uniValueFilenameCol+"' not found");
		}
		if(reqspec.uniValueFilename!=null) {
			filename = reqspec.uniValueFilename;
		}
		
		if(rs.next()) {
			//log.debug("rs: "+rs.getClass());
			try {
				if(!rs.isLast()) { // works better with h2, but not with oracle (so: try/catch)
					//if(rs.next()) { // not working ok with h2, oracle
					throw new BadRequestException("ResultSet has more than 1 row ["+queryName+"]");
				}
			}
			catch(SQLException e) { // oracle?
				log.debug("Error at 'isLast()': "+e);
			}
			
			if(reqspec.uniValueMimetypeCol!=null) {
				mimeType = rs.getString(reqspec.uniValueMimetypeCol);
			}
			//resp.addHeader(ResponseSpec.HEADER_CONTENT_TYPE, mimeType);
			resp.setContentType(mimeType);
			resp.setHeader(ResponseSpec.HEADER_ACCEPT_RANGES, ResponseSpec.HEADERVALUE_ACCEPT_RANGES_BYTES);
			if(reqspec.uniValueFilenameCol!=null) {
				filename = rs.getString(reqspec.uniValueFilenameCol);
			}
			if(filename!=null) {
				//XXX attachment OR inline?
				resp.setHeader(ResponseSpec.HEADER_CONTENT_DISPOSITION, "inline; filename=" + filename);
			}
			if(reqspec.isHeadMethod()) {
				log.debug("HEAD method: response body is empty");
				return;
			}
			
			try {
				// integer/double/date: just read the object/string... derby does not like getCharacterStream() on those
				if(Integer.class.equals( colType ) || Double.class.equals( colType ) || Date.class.equals( colType )) {
					WebUtils.setResponseUtf8(resp);
					Writer w = resp.getWriter();
					String s = rs.getString(reqspec.uniValueCol);
					if(s!=null) {
						w.write(s);
					}
				}
				else if(String.class.equals( colType )) {
					// "scalar" types / non-binary types
					Reader r = rs.getCharacterStream(reqspec.uniValueCol);
					if(r!=null) {
						WebUtils.setResponseUtf8(resp);
						if(reqspec.isRangeDefined()) {
							r.skip(reqspec.getRangeStart());
							resp.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
							resp.setHeader(ResponseSpec.HEADER_CONTENT_RANGE, "bytes "+reqspec.getRangeSpec()+"/*");
						}
						if(reqspec.isRangeEndDefined()) {
							IOUtil.pipeCharacterStreams(r, resp.getWriter(), reqspec.getRangeLength());
						}
						else {
							IOUtil.pipeCharacterStreams(r, resp.getWriter());
						}
						r.close();
					}
				}
				else {
					// types: Blob, Array, ResultSet, Object
					/*if(reqspec.isRangeEndDefined()) {
						Blob b = rs.getBlob(reqspec.uniValueCol);
						byte[] content = b.getBytes(reqspec.getRangeStart(), (int) (reqspec.getRangeLength()));
						resp.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
						resp.getOutputStream().write(content);
						return;
					}*/
					InputStream is = rs.getBinaryStream(reqspec.uniValueCol);
					if(is!=null) {
						if(reqspec.isRangeDefined()) {
							is.skip(reqspec.getRangeStart());
							resp.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
							resp.setHeader(ResponseSpec.HEADER_CONTENT_RANGE, "bytes "+reqspec.getRangeSpec()+"/*");
						}
						if(reqspec.isRangeEndDefined()) {
							IOUtil.pipeStreams(is, resp.getOutputStream(), reqspec.getRangeLength());
						}
						else {
							IOUtil.pipeStreams(is, resp.getOutputStream());
						}
						is.close();
					}
					else {
						// null return: null
						//throw new BadRequestException("Null stream [column="+reqspec.uniValueCol+"]");
					}
				}
			}
			catch(SQLException e) {
				resp.setContentType(MIME_TEXT);
				resp.setHeader(ResponseSpec.HEADER_CONTENT_DISPOSITION, ResponseSpec.HEADERVALUE_CONTENT_DISPOSITION_INLINE);
				throw e;
			}
		}
		else {
			throw new BadRequestException("ResultSet has no rows ["+queryName+"]");
		}
		
		/*if(rs.next()) {
			log.warn("more than 1 row, response may already be committed [query="+queryName+"]");
			throw new BadRequestException("ResultSet has more than 1 row ["+queryName+"]");
		}*/
	}
	
	/*
	 * possible syntaxes for commands/special queries
	 * - desc ; desc <table> //oracle-like
	 * - show catalogs; schemas; tables; columns; //mysql-like - http://dev.mysql.com/doc/refman/5.0/en/show.html;
	 *   h2-like - http://www.h2database.com/html/grammar.html#show
	 * - metadata.gettables(<schema>); metadata.getcolumns(<table>); //"jdbc"
	 * - \d+ <table> //postgresql
	 * - !dbinfo ; !describe ; !tables ; !columns <table> ; !exportedkeys ; !importedkeys ; !indexes ; !metadata ; !primarykeys, !procedures ; // sqlline - http://sqlline.sourceforge.net/
	 * - $showtables [<xxx>] ; $showcolumns <xxx> ; $tables [<xxx>] ; $columns <xxx> ; $schemas
	 * x exportedkeys, x importedkeys, x metadata
	 * TODO: indexes, primarykeys
	 * getCatalogs()? $metadata getCatalogs
	 */
	static final SqlCommand[] cmds = new SqlCommand[]{ new ShowSchemas(), new ShowTables(), new ShowColumns(), new ShowImportedKeys(), new ShowExportedKeys(), new ShowMetadata() };
	
	boolean trySqlCommand(Query relation, Connection conn, RequestSpec reqspec, HttpServletResponse resp) throws ClassNotFoundException, SQLException, NamingException, IOException {
		String sql = relation.getQuery();

		for(SqlCommand cmd: cmds) {
			if(cmd.matches(sql)) {
				ResultSet rs = null;
				try {
					rs = cmd.run(conn);
					//XXX: mayApplyLimitOffset should be true or false?
					dumpResultSet(rs, reqspec, relation.getSchemaName(), relation.getName(), /*pk*/ null, /*fks*/ null, /*uks*/ null, /*mayApplyLimitOffset*/ true, resp);
				}
				catch(SQLException e) {
					DBUtil.doRollback(conn);
					log.warn("exception in 'trySqlCommand'/"+cmd.getClass().getSimpleName()+": "+e+" ; sql:\n"+sql);
					throw e;
				}
				finally {
					if(rs!=null) { rs.close(); }
				}
				return true;
			}
		}
		
		return false;
	}
	
	protected boolean isStatusObject(String name) {
		if(name==null) {
			return false;
		}
		name = name.toUpperCase();
		
		try {
			DBObjectType.valueOf(name);
			return true;
		}
		catch(IllegalArgumentException e) {
			return false;
		}
	}
	
	/*static DBObjectType statusObject(String name) {
		if(name==null) {
			return null;
		}
		name = name.toUpperCase();
		
		try {
			DBObjectType type = DBObjectType.valueOf(name);
			return type;
		}
		catch(IllegalArgumentException e) {
			return null;
		}
	}*/
	
	public static String getObjectType(DBIdentifiable dbid) {
		//String ret = null;
		if(dbid instanceof Table) {
			return DBObjectType.TABLE.name();
		}
		else if(dbid instanceof Query) {
			return DBObjectType.QUERY.name();
		}
		else if(dbid instanceof View) {
			return DBObjectType.VIEW.name();
		}
		else if(dbid instanceof Relation){
			return DBObjectType.RELATION.name();
		}
		else if(dbid instanceof ExecutableObject) {
			return DBObjectType.EXECUTABLE.name();
		}
		throw new IllegalArgumentException("unknown object for getObjectType(): "+dbid);
		//return ret;
	}
	
	public static String getUsername(Subject currentUser) {
		if(currentUser==null) { return null; }
		return String.valueOf(currentUser.getPrincipal());
	}
	
	static int resolveMaxLimit(Integer defaultLimit, int maxLimit, String defaultProp, String maxProp) {
		if(defaultLimit!=null && defaultLimit > maxLimit) {
			log.warn(defaultProp+" ("+defaultLimit+") > "+maxProp+" ("+maxLimit+"): setting "+maxProp+" to "+defaultLimit);
			return defaultLimit;
		}
		return maxLimit;
	}

	int getLimit(Integer requestSpecLimit) {
		return getLimit(requestSpecLimit, defaultLimit, maxLimit);
	}
	
	static int getLimit(Integer requestSpecLimit, Integer defaultLimit, int maxLimit) {
		//log.info("requestSpecLimit="+requestSpecLimit+" ; defaultLimit="+defaultLimit+" ; maxLimit="+maxLimit);
		if(requestSpecLimit!=null) {
			return Math.min(requestSpecLimit, maxLimit);
		}
		if(defaultLimit!=null) {
			return Math.min(defaultLimit, maxLimit);
		}
		return maxLimit;
	}
	
	static void setSqlInfo(HttpServletRequest req, SQL sql) {
		if(sql==null) { return; }
		setSqlInfo(req, sql.getFinalSql(), sql.initialSql);
		//setSqlIndexOfInitial(req, sql.indexOfInitialSql());
		//setSqlLineOfInitial(req, sql.lineOfInitialSql());
	}

	static void setSqlInfo(HttpServletRequest req, String finalSql, String initialSql) {
		setSqlIndexOfInitial(req, SQL.indexOfInitialSql(finalSql, initialSql));
		setSqlLineOfInitial(req, SQL.lineOfInitialSql(finalSql, initialSql));
	}
	
	static void setSqlIndexOfInitial(HttpServletRequest req, int index) {
		req.setAttribute(RequestSpec.ATTR_SQL_INDEX_OF_INITIAL, index);
	}

	static void setSqlLineOfInitial(HttpServletRequest req, int line) {
		req.setAttribute(RequestSpec.ATTR_SQL_LINE_OF_INITIAL, line);
	}
	
	/*@SuppressWarnings("rawtypes")
	static <T> List<String> getSimpleClassNames(List<Class<T>> classes) {
		List<String> l = new ArrayList<String>();
		for(Class c: classes) {
			l.add(c.getSimpleName());
		}
		return l;
	}*/
	
	protected boolean isStrictMode() {
		return false;
	}
	
	protected String getBaseHref(HttpServletRequest req) {
		String sPath = req.getServletPath();
		return WebUtils.getRequestFullContext(req) +
				(sPath.startsWith("/") ? "" : "/") +
				sPath + "/";
	}
	
	public void checkPermission(Subject currentUser, String otype, ActionType atype, String objectName) {
		if(! isPermitted(currentUser, otype, atype, objectName)) {
			ShiroUtils.throwPermissionException(currentUser, otype+":"+atype, objectName);
		}
		/*if(isShiroEnabled() || currentUser!=null || !atype.equals(ActionType.SELECT)) {
			ShiroUtils.checkPermission(currentUser, otype+":"+atype, objectName);
		}*/
	}

	public boolean isPermitted(Subject currentUser, String otype, ActionType atype, String objectName) {
		if(isShiroEnabled() || currentUser!=null ||
			( !atype.equals(ActionType.SELECT) && !atype.equals(ActionType.STATUS ) )
			) {
			return ShiroUtils.isPermitted(currentUser, otype+":"+atype, objectName);
		}
		return true;
	}
	
	// DO NOT call before/on init()
	protected boolean isShiroEnabled() {
		if(shiroEnabled!=null) {
			return shiroEnabled;
		}
		
		boolean shiroEnabledLocal = ShiroUtils.isShiroEnabled();
		boolean authAllowDisabledShiro = Utils.getPropBool(prop, PROP_AUTH_SHIRO_ALLOW_DISABLED, false);

		if( (!authAllowDisabledShiro) && (!shiroEnabledLocal) ) {
			String msg = "shiro not available and disabling not allowed [authAllowDisabledShiro="+authAllowDisabledShiro+";shiroEnabledLocal="+shiroEnabledLocal+"]";
			log.warn(msg);
			throw new InternalServerException(msg);
		}
		
		shiroEnabled = shiroEnabledLocal;
		return shiroEnabled;
	}

	@Override
	protected void doProcess(HttpServletRequest req, HttpServletResponse resp) {
		throw new UnsupportedOperationException("doProcess");
	};

	@Override
	public String getDefaultUrlMapping() {
		return "/q/*";
	}

}
