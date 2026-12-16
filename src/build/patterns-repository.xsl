<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/patterns-repository.json ($config, a URL) into
  patterns-repository.xml, which the plugin reads at runtime (Sync patterns):

    <patternsRepository repository="https://github.com/my-org/patterns.git" branch="release"
          folder="plugin-patterns" checkAtStartup="true"/>

  The JSON file:
    {
      "repository": "https://github.com/my-org/patterns.git",
      "branch": "release",
      "folder": "plugin-patterns",
      "checkAtStartup": true
    }

  "repository": the https:// address of the git repository the patterns are published in
  (empty: the repository of pattern-requests.json; empty there too: the plugin uses the
  patterns it was built with). "branch" (default "release"): the branch holding the released
  patterns. "folder" (default "plugin-patterns"): the folder of that branch holding what the
  build writes into target/patterns-release (patterns.xml, patterns.archimate, rules.json,
  release.json). "checkAtStartup" (default true): whether Archi looks for newer patterns, in the
  background, each time it starts.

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
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: the file must contain a JSON object, e.g. { "repository": "https://github.com/my-org/patterns.git", "branch": "release" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($json)[not(. = ('repository', 'branch', 'folder', 'checkAtStartup'))]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "<xsl:value-of select="."/>" is not a setting. Use repository, branch, folder and checkAtStartup.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:for-each select="map:keys($json)[. != 'checkAtStartup']">
         <xsl:if test="not($json(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:if test="map:contains($json, 'checkAtStartup') and not($json?checkAtStartup instance of xs:boolean)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "checkAtStartup" must be true or false.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="repository" select="normalize-space(string($json?repository))"/>
      <xsl:variable name="branch" select="if (map:contains($json, 'branch') and normalize-space($json?branch) != '') then normalize-space($json?branch) else 'release'"/>
      <xsl:variable name="folder" select="replace(if (map:contains($json, 'folder')) then normalize-space($json?folder) else 'plugin-patterns', '^/+|/+$', '')"/>
      <xsl:if test="$repository != '' and not(matches($repository, '^https?://[^/\s]+/\S+$'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "repository" must be the https:// address of the git repository (the one for cloning over HTTPS); it is "<xsl:value-of select="$repository"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($branch, '[\s~^:?*\[\\]|\.\.|^/|//|/$')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "branch" must be a valid branch name (no spaces, ~ ^ : ? * [ \ or ..), e.g. "release"; it is "<xsl:value-of select="$branch"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($folder, '\.\.|\\')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/patterns-repository.json: "folder" must be a folder of the repository, e.g. "plugin-patterns"; it is "<xsl:value-of select="$folder"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$repository = ''">
         <xsl:call-template name="config-note"><xsl:with-param name="text">connectors/patterns-repository.json has no "repository": Sync patterns uses the repository of pattern-requests.json, or, without one, the plugin keeps the patterns it is built with.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <patternsRepository repository="{$repository}" branch="{$branch}" folder="{$folder}"
            checkAtStartup="{if (map:contains($json, 'checkAtStartup')) then string($json?checkAtStartup) else 'true'}"/>
   </xsl:template>
</xsl:stylesheet>
