<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/repository-connector.json ($connector, a URL) into
  repository-connector.xml, which the plugin reads at runtime:

    <repositoryConnector source="http://127.0.0.1:8000/">
       <header name="Authorization" value="..."/>
       <header name="Accept" value="application/json"/>
       <sync elementType="ApplicationComponent" sourceType="kind=component," sourceFilter="metadata.name=%element.name%"/>
       <sync elementType="ApplicationInterface" sourceType="kind=API," sourceFilter="metadata.cleanName=%element.name%"
             differentiator="metadata.name">
          <path attribute="swagger" path="items.metadata.spec.definition"/>
       </sync>
    </repositoryConnector>

  The JSON file:
    {
      "sourceConfig": { "source": "<base URL>", "<header name>": "<header value>", ... },
      "sync": [ { "elementType": "application-component", "sourceType": "...", "sourceFilter": "...",
                  "displayName": "Components by name", "itemName": "metadata.name",
                  "differentiator": "metadata.name",
                  "paths": [ { "attribute": "swagger", "path": "items.metadata.spec.definition" } ] } ]
    }

  "displayName" is optional: the entry's name in the Search repository list (by default
  its element type and filter, e.g. "application-component: kind=component,metadata.name=%element.name%").

  "itemName" is optional: in Search repository, where the name of each result is found
  inside it (names separated by dots), "metadata.name" by default.

  "differentiator" is optional: when the answer holds a list of items (e.g. "items": [...]),
  the path, inside each item, of the value that tells them apart (names separated by dots).
  When several items come back, the user is asked which one to use, by that value.

  "paths" is optional: where each attribute is found in the response JSON, as names
  separated by dots. Where the response has a list, the rest of the path is looked up in
  every item. The attribute "swagger" is used by Import Swagger on application interfaces.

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
            <xsl:if test="exists($entry?paths) and not($entry?paths instance of array(*))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "paths" must be an array of { "attribute": ..., "path": ... }.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?differentiator) and (not($entry?differentiator instance of xs:string)
                          or not(matches(normalize-space($entry?differentiator), '^[^.\s]+(\.[^.\s]+)*$')))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "differentiator" must be names separated by dots, such as metadata.name.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?displayName) and (not($entry?displayName instance of xs:string) or normalize-space($entry?displayName) = '')">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "displayName" must be some text.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?itemName) and (not($entry?itemName instance of xs:string)
                          or not(matches(normalize-space($entry?itemName), '^[^.\s]+(\.[^.\s]+)*$')))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "itemName" must be names separated by dots, such as metadata.name.</xsl:message>
            </xsl:if>
            <xsl:variable name="paths" select="if (exists($entry?paths)) then $entry?paths?* else ()"/>
            <xsl:for-each select="$paths">
               <xsl:variable name="n" select="position()"/>
               <xsl:if test="not(. instance of map(*)) or not(.?attribute instance of xs:string) or normalize-space(.?attribute) = ''
                             or not(.?path instance of xs:string)">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>, path <xsl:value-of select="$n"/> needs an "attribute" and a "path" (both text).</xsl:message>
               </xsl:if>
               <xsl:if test="not(matches(normalize-space(.?path), '^[^.\s]+(\.[^.\s]+)*$'))">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: path "<xsl:value-of select=".?path"/>" for "<xsl:value-of select=".?attribute"/>" must be names separated by dots, such as items.metadata.spec.definition.</xsl:message>
               </xsl:if>
               <xsl:variable name="attribute" select="normalize-space(.?attribute)"/>
               <xsl:if test="exists($paths[position() lt $n][normalize-space(string(.?attribute)) = $attribute])">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> lists the attribute "<xsl:value-of select="$attribute"/>" more than once in "paths".</xsl:message>
               </xsl:if>
            </xsl:for-each>
            <xsl:for-each select="$resolved">
               <sync elementType="{.}" sourceType="{$entry?sourceType}" sourceFilter="{$entry?sourceFilter}">
                  <xsl:if test="exists($entry?displayName)">
                     <xsl:attribute name="displayName" select="normalize-space($entry?displayName)"/>
                  </xsl:if>
                  <xsl:if test="exists($entry?itemName)">
                     <xsl:attribute name="itemName" select="normalize-space($entry?itemName)"/>
                  </xsl:if>
                  <xsl:if test="exists($entry?differentiator)">
                     <xsl:attribute name="differentiator" select="normalize-space($entry?differentiator)"/>
                  </xsl:if>
                  <xsl:for-each select="$paths">
                     <path attribute="{normalize-space(.?attribute)}" path="{normalize-space(.?path)}"/>
                  </xsl:for-each>
               </sync>
            </xsl:for-each>
         </xsl:for-each>
      </repositoryConnector>
   </xsl:template>
</xsl:stylesheet>
