<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/status.json ($status, a URL) into status.xml, which the plugin
  reads at runtime:

    <status propertyName="Status" allTypes="true">
       <value name="Draft"/>
       <value name="Approved"/>
    </status>

  The JSON file:
    {
      "propertyName": "Status",
      "elementTypes": ["application-component"],      optional: absent or empty means every element
      "values": ["Draft", "Proposed", "Approved", "Implemented", "Retired"]
    }

  elementTypes take Archi element names in PascalCase (ApplicationComponent) or
  kebab-case (application-component), or groups such as $ApplicationElements$; they
  are written as <type name="..."/> and allTypes is then false.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="status" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="parse-json(unparsed-text($status))"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?propertyName instance of xs:string) or normalize-space($config?propertyName) = ''
                    or not($config?values instance of array(*)) or array:size($config?values) = 0">
         <xsl:message terminate="yes">status.json: the file must be an object with a "propertyName" (text) and a non-empty "values" array.</xsl:message>
      </xsl:if>
      <xsl:if test="exists($config?elementTypes) and not($config?elementTypes instance of array(*))">
         <xsl:message terminate="yes">status.json: "elementTypes" must be an array such as ["application-component"] (or be left out for every element).</xsl:message>
      </xsl:if>

      <xsl:variable name="resolved" as="xs:string*">
         <xsl:for-each select="$config?elementTypes?*">
            <xsl:variable name="raw" select="normalize-space(string(.))"/>
            <!-- application-component -> ApplicationComponent -->
            <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
            <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
            <xsl:choose>
               <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
               <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
               <xsl:otherwise>
                  <xsl:message terminate="yes">status.json: unknown element type "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:message>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:for-each>
      </xsl:variable>

      <status propertyName="{normalize-space($config?propertyName)}" allTypes="{empty($resolved)}">
         <xsl:for-each select="distinct-values($resolved)">
            <type name="{.}"/>
         </xsl:for-each>
         <xsl:variable name="values" select="$config?values?*"/>
         <xsl:for-each select="$values">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of xs:string) or normalize-space(.) = ''">
               <xsl:message terminate="yes">status.json: value <xsl:value-of select="$i"/> must be a non-empty text, e.g. "Approved".</xsl:message>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.)"/>
            <xsl:if test="count($values[lower-case(normalize-space(string(.))) = lower-case($name)]) gt 1">
               <xsl:message terminate="yes">status.json: the value "<xsl:value-of select="$name"/>" is listed more than once.</xsl:message>
            </xsl:if>
            <value name="{$name}"/>
         </xsl:for-each>
      </status>
   </xsl:template>
</xsl:stylesheet>
