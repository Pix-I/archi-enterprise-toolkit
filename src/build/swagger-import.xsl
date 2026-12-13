<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/swagger-import.json ($config, a URL) into swagger-import.xml,
  which the plugin reads at runtime, and checks the sample Swagger files bundled with
  the plugin ($samplesDir, a folder URL, and $samples, their file names separated by commas):

    <swaggerImport swaggerProperty="swagger" baseUrlProperty="base-url"
                   methodProperty="http-method" pathProperty="path">
       <colour method="GET" value="#D4EDDA"/>
       <sample name="demo-api" title="Demo API"/>
    </swaggerImport>

  The JSON file:
    {
      "swaggerProperty": "swagger",        property on an application interface that says where its Swagger is
      "baseUrlProperty": "base-url",       property the API's base URL is written to, on the interface
      "methodProperty": "http-method",     property each application service gets with its HTTP method
      "pathProperty": "path",              property each application service gets with its path
      "methodColours": { "GET": "#D4EDDA", ... }   fill colour of the services on views, per method (optional)
    }

  Each sample must be a Swagger 2.0 or OpenAPI 3.x JSON object with "paths" (or, from
  OpenAPI 3.1, only "webhooks").

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="samplesDir" as="xs:string" required="yes"/>
   <xsl:param name="samples" as="xs:string" required="yes"/>

   <!-- QUERY is new in OpenAPI 3.2 -->
   <xsl:variable name="methods" select="('GET', 'PUT', 'POST', 'DELETE', 'OPTIONS', 'HEAD', 'PATCH', 'TRACE', 'QUERY')"/>

   <xsl:template match="/">
      <xsl:variable name="json" select="cfg:json($config)"/>
      <xsl:if test="not($json instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">swagger-import.json: the file must be an object.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="('swaggerProperty', 'baseUrlProperty', 'methodProperty', 'pathProperty')">
         <xsl:if test="not($json(current()) instance of xs:string) or normalize-space($json(current())) = ''">
            <xsl:call-template name="config-error"><xsl:with-param name="text">swagger-import.json: "<xsl:value-of select="."/>" must be a property name (text).</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="colours" select="$json?methodColours"/>
      <xsl:if test="exists($colours) and not($colours instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">swagger-import.json: "methodColours" must be an object such as { "GET": "#D4EDDA" }.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <swaggerImport swaggerProperty="{normalize-space($json?swaggerProperty)}"
                     baseUrlProperty="{normalize-space($json?baseUrlProperty)}"
                     methodProperty="{normalize-space($json?methodProperty)}"
                     pathProperty="{normalize-space($json?pathProperty)}">
         <xsl:for-each select="if (exists($colours)) then sort(map:keys($colours)) else ()">
            <xsl:variable name="method" select="upper-case(normalize-space(.))"/>
            <xsl:if test="not($method = $methods)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">swagger-import.json: methodColours "<xsl:value-of select="."/>" is not an HTTP method. Use one of: <xsl:value-of select="$methods" separator=", "/>.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="not($colours(current()) instance of xs:string) or not(matches($colours(current()), '^#[0-9A-Fa-f]{6}$'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">swagger-import.json: methodColours "<xsl:value-of select="."/>" must be a hex colour like #D4EDDA.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <colour method="{$method}" value="{upper-case($colours(current()))}"/>
         </xsl:for-each>

         <xsl:for-each select="tokenize($samples, ',')[normalize-space()]">
            <xsl:variable name="file" select="normalize-space(.)"/>
            <xsl:variable name="sample" select="cfg:json($samplesDir || '/' || encode-for-uri($file))"/>
            <xsl:if test="not($sample instance of map(*))
                          or not($sample?swagger instance of xs:string or $sample?openapi instance of xs:string)
                          or not($sample?paths instance of map(*) or ($sample?openapi instance of xs:string and $sample?webhooks instance of map(*)))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">swagger/<xsl:value-of select="$file"/>: a sample must be a Swagger 2.0 or OpenAPI 3 JSON object with "swagger" or "openapi" and "paths" (or, from OpenAPI 3.1, "webhooks").</xsl:with-param></xsl:call-template>
            </xsl:if>
            <sample name="{replace($file, '\.json$', '')}" title="{string($sample?info?title)}"/>
         </xsl:for-each>
      </swaggerImport>
   </xsl:template>
</xsl:stylesheet>
