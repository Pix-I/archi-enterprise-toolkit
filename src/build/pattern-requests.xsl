<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/pattern-requests.json ($config, a URL) into pattern-requests.xml,
  which the plugin reads at runtime (Request new pattern / technology stack, Submit pattern
  request, Ongoing requests):

    <patternRequests repository="https://github.com/my-org/patterns.git" baseBranch="main"
          branchPrefix="pattern-request/" folder="pattern-requests"/>

  The JSON file:
    {
      "repository": "https://github.com/my-org/patterns.git",
      "baseBranch": "main",
      "branchPrefix": "pattern-request/",
      "folder": "pattern-requests"
    }

  "repository": the https:// address of the git repository the requests are pushed to (empty:
  requests can be drawn but not submitted). "baseBranch" (default: the repository's default
  branch): the branch each request branch starts from. "branchPrefix" (default
  "pattern-request/"): the start of each request branch's name, also how Ongoing requests finds
  them. "folder" (default "pattern-requests"): where in the repository each request's files go.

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
      <xsl:variable name="json" select="if (unparsed-text-available($config)) then cfg:json($config) else map { }"/>
      <xsl:if test="not($json instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: the file must contain a JSON object, e.g. { "repository": "https://github.com/my-org/patterns.git" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($json)[not(. = ('repository', 'baseBranch', 'branchPrefix', 'folder'))]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "<xsl:value-of select="."/>" is not a setting. Use repository, baseBranch, branchPrefix and folder.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:for-each select="map:keys($json)">
         <xsl:if test="not($json(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="repository" select="normalize-space(string($json?repository))"/>
      <xsl:variable name="prefix" select="if (map:contains($json, 'branchPrefix')) then normalize-space($json?branchPrefix) else 'pattern-request/'"/>
      <xsl:variable name="folder" select="replace(if (map:contains($json, 'folder')) then normalize-space($json?folder) else 'pattern-requests', '^/+|/+$', '')"/>
      <xsl:if test="$repository != '' and not(matches($repository, '^https?://[^/\s]+/\S+$'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "repository" must be the https:// address of the git repository (the one for cloning over HTTPS); it is "<xsl:value-of select="$repository"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$prefix = '' or matches($prefix, '[\s~^:?*\[\\]|\.\.|^/|//')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "branchPrefix" must start a valid branch name (no spaces, ~ ^ : ? * [ \ or ..), e.g. "pattern-request/"; it is "<xsl:value-of select="$prefix"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($folder, '\.\.|\\')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "folder" must be a folder of the repository, e.g. "pattern-requests"; it is "<xsl:value-of select="$folder"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$repository = ''">
         <xsl:call-template name="config-note"><xsl:with-param name="text">connectors/pattern-requests.json has no "repository": pattern requests can be drawn but not submitted.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <patternRequests repository="{$repository}" baseBranch="{normalize-space(string($json?baseBranch))}"
            branchPrefix="{$prefix}" folder="{$folder}"/>
   </xsl:template>
</xsl:stylesheet>
