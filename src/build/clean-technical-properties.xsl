<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/properties/clean-technical-properties.json ($clean, a URL) into
  clean-technical-properties.xml, which Archi Toolbox > Clean technical properties reads at runtime:

    <clean>
       <property name="Applied patterns" elements="false" relationships="false" views="true"/>
       <property name="derived" value="true" elements="false" relationships="true" views="false"/>
       <property name="technology-stack" elements="true" relationships="false" views="false">
          <type name="Node"/>
       </property>
    </clean>

  The JSON file:
    {
      "properties": [
        { "propertyName": "Applied patterns", "on": ["views"] },
        { "propertyName": "derived", "value": "true", "on": ["relationships"] },
        { "propertyName": "technology-stack", "elementTypes": ["$TechnologyElements$"] }
      ]
    }

  "propertyName" is required; names and values are compared ignoring case and surrounding
  spaces. "value", when given, removes the property only when it has that value. "on" is
  where it is removed: any of "elements", "relationships" and "views" (default: all three, or
  elements only when "elementTypes" is given). "elementTypes" narrows the elements to these
  types: Archi element names in PascalCase (ApplicationComponent) or kebab-case
  (application-component), or groups such as $TechnologyElements$.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="clean" as="xs:string" required="yes"/>

   <xsl:variable name="file" select="'clean-technical-properties.json'"/>
   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="places" select="('elements', 'relationships', 'views')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($clean)"/>
      <xsl:if test="not($config instance of map(*)) or not($config?properties instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the file must be an object with a "properties" array.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <clean>
         <xsl:for-each select="$config?properties?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?propertyName instance of xs:string) or normalize-space(.?propertyName) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: entry <xsl:value-of select="$i"/> needs a "propertyName" (text).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.?propertyName)"/>
            <xsl:if test="exists(.?value) and not(.?value instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: "<xsl:value-of select="$name"/>" has a "value" that is not text.</xsl:with-param></xsl:call-template>
            </xsl:if>

            <!-- elementTypes: names or groups -->
            <xsl:variable name="rawTypes" select="if (. instance of map(*) and exists(.?elementTypes)) then (if (.?elementTypes instance of array(*)) then .?elementTypes?* else .?elementTypes) else ()"/>
            <xsl:variable name="resolved" as="xs:string*">
               <xsl:for-each select="$rawTypes">
                  <xsl:variable name="raw" select="normalize-space(string(.))"/>
                  <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
                  <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
                  <xsl:choose>
                     <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
                     <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                     <xsl:otherwise>
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: "<xsl:value-of select="$name"/>" has an unknown element type "<xsl:value-of select="$raw"/>". Use an Archi element name such as node or Node, or a group such as $TechnologyElements$.</xsl:with-param></xsl:call-template>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
            </xsl:variable>

            <!-- on: where it is removed -->
            <xsl:variable name="rawOn" select="if (exists(.?on)) then (if (.?on instance of array(*)) then .?on?* else .?on) else ()"/>
            <xsl:variable name="on" select="for $o in $rawOn return lower-case(normalize-space(string($o)))"/>
            <xsl:for-each select="$on[not(. = $places)]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: "<xsl:value-of select="$name"/>" has "on" = "<xsl:value-of select="."/>"; use "elements", "relationships" or "views".</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <xsl:if test="exists($resolved) and exists($on) and not('elements' = $on)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: "<xsl:value-of select="$name"/>" has "elementTypes" but its "on" leaves out "elements".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="where" select="if (exists($on)) then $on else if (exists($resolved)) then 'elements' else $places"/>

            <property name="{$name}">
               <xsl:if test="exists(.?value)">
                  <xsl:attribute name="value" select="normalize-space(.?value)"/>
               </xsl:if>
               <xsl:attribute name="elements" select="'elements' = $where"/>
               <xsl:attribute name="relationships" select="'relationships' = $where"/>
               <xsl:attribute name="views" select="'views' = $where"/>
               <xsl:for-each select="distinct-values($resolved)">
                  <type name="{.}"/>
               </xsl:for-each>
            </property>
         </xsl:for-each>
      </clean>
   </xsl:template>
</xsl:stylesheet>
