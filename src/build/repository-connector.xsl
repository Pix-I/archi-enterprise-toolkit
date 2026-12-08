<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/repository-connector.json ($connector, a URL) into
  repository-connector.xml, which the plugin reads at runtime:

    <repositoryConnector source="http://127.0.0.1:8000/">
       <header name="Authorization" value="..."/>
       <header name="Accept" value="application/json"/>
       <sync elementType="ApplicationComponent" sourceType="kind=component," sourceFilter="metadata.name=%element.name%"/>
    </repositoryConnector>

  The JSON file:
    {
      "sourceConfig": { "source": "<base URL>", "<header name>": "<header value>", ... },
      "sync": [ { "elementType": "application-component", "sourceType": "...", "sourceFilter": "..." } ]
    }

  Every sourceConfig entry other than "source" is sent as an HTTP header.
  elementType is an Archi element name in PascalCase (ApplicationComponent) or
  kebab-case (application-component), or a group such as $ApplicationElements$.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="connector" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="parse-json(unparsed-text($connector))"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?sourceConfig instance of map(*))
                    or not($config?sync instance of array(*))">
         <xsl:message terminate="yes">repository-connector.json: the file must be an object with a "sourceConfig" object and a "sync" array.</xsl:message>
      </xsl:if>
      <xsl:variable name="sourceConfig" select="$config?sourceConfig"/>
      <xsl:variable name="source" select="normalize-space(string($sourceConfig?source))"/>
      <xsl:if test="not(matches($source, '^https?://[^/:\s]+(:[0-9]+)?(/.*)?$'))">
         <xsl:message terminate="yes">repository-connector.json: sourceConfig "source" must be an http(s) URL such as http://127.0.0.1:8000/, not "<xsl:value-of select="$source"/>".</xsl:message>
      </xsl:if>

      <repositoryConnector source="{$source}">
         <xsl:for-each select="sort(map:keys($sourceConfig)[. ne 'source'])">
            <xsl:variable name="name" select="."/>
            <xsl:if test="not($sourceConfig($name) instance of xs:string) or not(matches($name, '^[A-Za-z0-9!#$%&amp;''*+.^_`|~-]+$'))">
               <xsl:message terminate="yes">repository-connector.json: sourceConfig "<xsl:value-of select="$name"/>" must be a header name with a text value.</xsl:message>
            </xsl:if>
            <header name="{$name}" value="{$sourceConfig($name)}"/>
         </xsl:for-each>

         <xsl:for-each select="$config?sync?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or not(.?elementType instance of xs:string)
                          or not(.?sourceType instance of xs:string)
                          or not(.?sourceFilter instance of xs:string)">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> needs "elementType", "sourceType" and "sourceFilter" (all text).</xsl:message>
            </xsl:if>
            <xsl:if test="count(tokenize(.?sourceFilter, '%', 'q')) mod 2 = 0">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> has an unclosed % in sourceFilter "<xsl:value-of select=".?sourceFilter"/>".</xsl:message>
            </xsl:if>
            <xsl:variable name="raw" select="normalize-space(.?elementType)"/>
            <!-- application-component -> ApplicationComponent -->
            <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
            <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
            <xsl:variable name="entry" select="."/>
            <xsl:variable name="resolved" as="xs:string*">
               <xsl:choose>
                  <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
                  <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                  <xsl:otherwise>
                     <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> has unknown elementType "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:message>
                  </xsl:otherwise>
               </xsl:choose>
            </xsl:variable>
            <xsl:for-each select="$resolved">
               <sync elementType="{.}" sourceType="{$entry?sourceType}" sourceFilter="{$entry?sourceFilter}"/>
            </xsl:for-each>
         </xsl:for-each>
      </repositoryConnector>
   </xsl:template>
</xsl:stylesheet>
