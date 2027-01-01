<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/application-lookup.json ($config, a URL) into application-lookup.xml,
  which Application referential > Look up in Backstage reads at runtime:

    <applicationLookup path="api/catalog/entities/by-query?filter=kind={kind},spec.type={componentType},metadata.name={name}"
          kind="component" componentType="service"/>

  The JSON file (every key optional):
    {
      "path": "api/catalog/entities/by-query?filter=kind={kind},spec.type={componentType},metadata.name={name}",
      "kind": "component",
      "componentType": "service"
    }

  "path" is the address called after the repository connector's source (the Backstage, in
  config/connectors/repository-connector.json), with placeholders: {kind}, {componentType},
  {name} (the application's appName as a Backstage name: lower case, "Customer Portal" is
  customer-portal), {shortName} (its shortAppName the same way, else {name}), {id} (its appId as
  written), {title} (its name as written) and {namespace} (default). A filter left
  without a value (spec.type= when componentType is empty) is dropped. "kind" is the entity
  kind (default component); "componentType" the Component's spec.type, e.g. service or website
  (empty: any type). An application with a Backstage reference in the CSV is read by it instead.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <xsl:variable name="settings" select="cfg:json($config)"/>
      <xsl:if test="not($settings instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">application-lookup.json: the file must be an object, e.g. { "path": "...", "kind": "component", "componentType": "service" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="known" select="('path', 'kind', 'componentType')"/>
      <xsl:for-each select="map:keys($settings)">
         <xsl:if test="not(. = $known)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">application-lookup.json: "<xsl:value-of select="."/>" is not a setting. Use path, kind and componentType.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="not($settings(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">application-lookup.json: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="path" select="normalize-space(($settings?path, 'api/catalog/entities/by-query?filter=kind={kind},spec.type={componentType},metadata.name={name}')[1])"/>
      <xsl:if test="$path = '' or matches($path, '^[a-z]+://')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">application-lookup.json: "path" must be the address after the Backstage's URL (the repository connector's source), e.g. api/catalog/entities/by-query?filter=kind={kind},metadata.name={name}, not "<xsl:value-of select="$path"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="unknown" select="analyze-string($path, '\{([^}]*)\}')//*:group[@nr = 1][not(. = ('kind', 'componentType', 'name', 'shortName', 'id', 'title', 'namespace'))]"/>
      <xsl:if test="exists($unknown)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">application-lookup.json: "path" has the placeholder {<xsl:value-of select="$unknown[1]"/>}. Use {kind}, {componentType}, {name}, {shortName}, {id}, {title} or {namespace}.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="not(some $p in ('{name}', '{shortName}', '{id}', '{title}') satisfies contains($path, $p))">
         <xsl:call-template name="config-warning"><xsl:with-param name="text">application-lookup.json: "path" has none of {name}, {shortName}, {id} and {title}, so every application is looked up at the same address.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <applicationLookup path="{$path}" kind="{lower-case(normalize-space(($settings?kind, 'component')[1]))}"
            componentType="{normalize-space(($settings?componentType, '')[1])}"/>
   </xsl:template>
</xsl:stylesheet>
