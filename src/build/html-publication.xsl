<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/html-publication.json ($config, a URL) into html-publication.xml, which
  the plugin reads at runtime (Publish HTML pages). It is also published with the patterns
  (target/patterns-release), so Sync patterns brings a project's own to every Archi:

    <htmlPublication>
       <central label="Promote to central repo" repository="https://..." branch="html-pages" folder="pages"/>
       <validate label="Validate the diagrams"/>
       <archive label="Promote to archived repo" repository="https://..." branch="html-archive" folder="pages"/>
    </htmlPublication>

  "label" (optional in each step): the step's text in the menu and its windows. "repository": the
  https:// address of the git repository the pages are pushed to (empty: the patterns repository,
  pattern-requests.json). "branch" (default html-pages, html-archive): the branch they are
  committed to, created when missing. "folder" (default pages): where in the branch they go.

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
   <xsl:variable name="file" select="'connectors/html-publication.json: '"/>

   <xsl:template match="/">
      <xsl:variable name="json" select="if (unparsed-text-available($config)) then cfg:json($config) else map { }"/>
      <xsl:if test="not($json instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || 'the file must contain a JSON object with central, validate and archive.'"/></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($json)[not(. = ('central', 'validate', 'archive'))]">
         <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;' || . || '&quot; is not a step. Use central, validate and archive.'"/></xsl:call-template>
      </xsl:for-each>
      <xsl:variable name="steps" as="element()*">
         <xsl:call-template name="step">
            <xsl:with-param name="json" select="$json"/>
            <xsl:with-param name="name" select="'central'"/>
            <xsl:with-param name="defaults" select="map { 'label': 'Promote to central repo', 'repository': '', 'branch': 'html-pages', 'folder': 'pages' }"/>
         </xsl:call-template>
         <xsl:call-template name="step">
            <xsl:with-param name="json" select="$json"/>
            <xsl:with-param name="name" select="'validate'"/>
            <xsl:with-param name="defaults" select="map { 'label': 'Validate the diagrams' }"/>
         </xsl:call-template>
         <xsl:call-template name="step">
            <xsl:with-param name="json" select="$json"/>
            <xsl:with-param name="name" select="'archive'"/>
            <xsl:with-param name="defaults" select="map { 'label': 'Promote to archived repo', 'repository': '', 'branch': 'html-archive', 'folder': 'pages' }"/>
         </xsl:call-template>
      </xsl:variable>
      <xsl:variable name="central" select="$steps[self::central]"/>
      <xsl:variable name="archive" select="$steps[self::archive]"/>
      <xsl:if test="$central/@repository = $archive/@repository and $central/@branch = $archive/@branch and $central/@folder = $archive/@folder">
         <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;central&quot; and &quot;archive&quot; are the same place. Give one of them another repository, branch or folder.'"/></xsl:call-template>
      </xsl:if>
      <htmlPublication>
         <xsl:sequence select="$steps"/>
      </htmlPublication>
   </xsl:template>

   <!-- One step's element, from its JSON object and the settings it can have with their defaults. -->
   <xsl:template name="step">
      <xsl:param name="json" as="map(*)"/>
      <xsl:param name="name" as="xs:string"/>
      <xsl:param name="defaults" as="map(*)"/>
      <xsl:variable name="step" select="if (map:contains($json, $name)) then $json($name) else map { }"/>
      <xsl:if test="not($step instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;' || $name || '&quot; must be an object, e.g. { &quot;label&quot;: &quot;' || $defaults?label || '&quot; }.'"/></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($step)">
         <xsl:if test="not(map:contains($defaults, .))">
            <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;' || . || '&quot; is not a setting of &quot;' || $name || '&quot;. Use ' || string-join(sort(map:keys($defaults)), ', ') || '.'"/></xsl:call-template>
         </xsl:if>
         <xsl:if test="not($step(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;' || . || '&quot; of &quot;' || $name || '&quot; must be text.'"/></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="values" select="map:merge(for $key in map:keys($defaults) return map { $key:
            let $text := normalize-space(($step($key), $defaults($key))[1])
            return if ($key = 'folder') then replace($text, '^/+|/+$', '') else $text })"/>
      <xsl:if test="$values?label = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;label&quot; of &quot;' || $name || '&quot; is empty: it is the text of the menu entry.'"/></xsl:call-template>
      </xsl:if>
      <xsl:if test="map:contains($values, 'branch')">
         <xsl:if test="$values?repository != '' and not(matches($values?repository, '^https?://[^/\s]+/\S+$'))">
            <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;repository&quot; of &quot;' || $name || '&quot; must be the https:// address of the git repository (the one for cloning over HTTPS); it is &quot;' || $values?repository || '&quot;.'"/></xsl:call-template>
         </xsl:if>
         <xsl:if test="$values?branch = '' or matches($values?branch, '[\s~^:?*\[\\]|\.\.|^/|//|/$')">
            <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;branch&quot; of &quot;' || $name || '&quot; must be a valid branch name (no spaces, ~ ^ : ? * [ \ or ..), e.g. &quot;' || $defaults?branch || '&quot;; it is &quot;' || $values?branch || '&quot;.'"/></xsl:call-template>
         </xsl:if>
         <xsl:if test="matches($values?folder, '\\|(^|/)\.')">
            <xsl:call-template name="config-error"><xsl:with-param name="text" select="$file || '&quot;folder&quot; of &quot;' || $name || '&quot; must be a folder of the repository, e.g. &quot;pages&quot;; it is &quot;' || $values?folder || '&quot;.'"/></xsl:call-template>
         </xsl:if>
      </xsl:if>
      <xsl:element name="{$name}">
         <xsl:for-each select="('label', 'repository', 'branch', 'folder')[map:contains($values, .)]">
            <xsl:attribute name="{.}" select="$values(.)"/>
         </xsl:for-each>
      </xsl:element>
   </xsl:template>
</xsl:stylesheet>
