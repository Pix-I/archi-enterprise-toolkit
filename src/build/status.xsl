<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/set-values/status.json ($status, a URL) into status.xml, which the plugin
  reads at runtime (the Set status menu and the status notes):

    <status propertyName="Status" allTypes="true">
       <value name="New" letter="N" colour="#1F8A4C"/>
       <value name="Approved"/>
    </status>

  The JSON file:
    {
      "propertyName": "Status",
      "elementTypes": ["application-component"],      optional: absent or empty means every element and relationship
      "values": [
        { "name": "New", "letter": "N", "colour": "#1F8A4C" },
        "Approved"
      ]
    }

  Each value is either its name, or an object with a "name" and, optionally, a "letter" and
  a "colour" (#RRGGBB, both or neither): a value with a letter and a colour has a status
  note, the small coloured note with the letter in the top-left corner of the element on
  views, added by Set status and by Archi Toolbox > Status notes. On a relationship, the
  colour is the line colour of its connections on the active view (Set status).

  elementTypes take Archi element names in PascalCase (ApplicationComponent) or
  kebab-case (application-component), groups such as $ApplicationElements$, or
  relationships (flow, flow-relationship or FlowRelationship); they
  are written as <type name="..."/> and allTypes is then false.

  Also used for config/model/set-values/access-channel.json (Set access channel, $file names the file
  in messages); there letters and colours are not used.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="status" as="xs:string" required="yes"/>
   <!-- The file's name in messages: status.json, or access-channel.json (Set access channel) -->
   <xsl:param name="file" as="xs:string" select="'status.json'"/>

   <xsl:variable name="relationshipTypes" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>
   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction', $relationshipTypes)"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($status)"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?propertyName instance of xs:string) or normalize-space($config?propertyName) = ''
                    or not($config?values instance of array(*)) or array:size($config?values) = 0">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the file must be an object with a "propertyName" (text) and a non-empty "values" array.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="exists($config?elementTypes) and not($config?elementTypes instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: "elementTypes" must be an array such as ["application-component"] (or be left out for every element).</xsl:with-param></xsl:call-template>
      </xsl:if>

      <xsl:variable name="resolved" as="xs:string*">
         <xsl:for-each select="$config?elementTypes?*">
            <xsl:variable name="raw" select="normalize-space(string(.))"/>
            <!-- application-component -> ApplicationComponent -->
            <xsl:variable name="pascal0" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
            <!-- flow -> FlowRelationship -->
            <xsl:variable name="pascal" select="if ($pascal0 || 'Relationship' = $relationshipTypes) then $pascal0 || 'Relationship' else $pascal0"/>
            <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
            <xsl:choose>
               <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
               <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
               <xsl:otherwise>
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: unknown element type "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, a group such as $ApplicationElements$, or a relationship such as flow or flow-relationship.</xsl:with-param></xsl:call-template>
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
            <xsl:variable name="raw" select="if (. instance of map(*)) then .?name else ."/>
            <xsl:if test="not($raw instance of xs:string) or normalize-space($raw) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: value <xsl:value-of select="$i"/> must be a non-empty text, e.g. "Approved", or an object with a "name", e.g. { "name": "New", "letter": "N", "colour": "#1F8A4C" }.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space($raw)"/>
            <xsl:if test="count($values[lower-case(normalize-space(string(if (. instance of map(*)) then .?name else .))) = lower-case($name)]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the value "<xsl:value-of select="$name"/>" is listed more than once.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="letter" select="if (. instance of map(*)) then .?letter else ()"/>
            <xsl:variable name="colour" select="if (. instance of map(*)) then .?colour else ()"/>
            <xsl:if test="exists($letter) != exists($colour)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the value "<xsl:value-of select="$name"/>" needs both a "letter" and a "colour" for its status note (or neither, for no note).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($letter) and (not($letter instance of xs:string) or normalize-space($letter) = '')">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the value "<xsl:value-of select="$name"/>" has an empty "letter"; use a short text such as "N".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($colour) and not(string($colour) instance of xs:string and matches(string($colour), '^#[0-9A-Fa-f]{6}$'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the value "<xsl:value-of select="$name"/>" has colour "<xsl:value-of select="$colour"/>"; use a hex colour like #1F8A4C.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test=". instance of map(*)">
               <xsl:variable name="unknown" select="map:keys(.)[not(. = ('name', 'letter', 'colour'))]"/>
               <xsl:if test="exists($unknown)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$file"/>: the value "<xsl:value-of select="$name"/>" has an unknown field "<xsl:value-of select="$unknown[1]"/>"; use "name", "letter" and "colour".</xsl:with-param></xsl:call-template>
               </xsl:if>
            </xsl:if>
            <value name="{$name}">
               <xsl:if test="exists($letter)">
                  <xsl:attribute name="letter" select="normalize-space($letter)"/>
                  <xsl:attribute name="colour" select="upper-case($colour)"/>
               </xsl:if>
            </value>
         </xsl:for-each>
      </status>
   </xsl:template>
</xsl:stylesheet>
