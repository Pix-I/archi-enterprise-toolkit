<?xml version="1.0" encoding="UTF-8"?>
<!--
  The diagram types of config/model/views/diagram-types.json:
    {
      "diagramTypes": [
        { "name": "Business support", "description": "...", "connectedDiagrams": ["Application architecture"] }
      ]
    }
  f:diagramTypes reads and checks the file and returns one map per type, in file order:
  map { 'name': ..., 'description': ..., 'connected': (names) }. f:diagramTypeNames checks
  a "diagramType" list of a rule and returns the names as written in diagram-types.json
  (upper and lower case and extra spaces are ignored when matching).

  Included by diagram-types.xsl, rules.xsl and generate.xsl.
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all">

   <xsl:function name="f:typeKey" as="xs:string">
      <xsl:param name="name"/>
      <xsl:sequence select="lower-case(normalize-space(string($name)))"/>
   </xsl:function>

   <xsl:function name="f:diagramTypes" as="map(*)*">
      <xsl:param name="url" as="xs:string"/>
      <xsl:variable name="label" select="'diagram-types.json'"/>
      <xsl:variable name="text" as="xs:string">
         <xsl:try select="unparsed-text($url, 'UTF-8')">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file is missing or can't be read as UTF-8 text (it lists the diagram types, see rules.md).</xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:variable name="json" as="item()?">
         <xsl:try select="parse-json($text)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($json instance of map(*)) or not($json?diagramTypes instance of array(*))
                    or (some $k in map:keys($json) satisfies $k ne 'diagramTypes')">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/> must be { "diagramTypes": [ { "name": ..., "description": ..., "connectedDiagrams": [...] } ] }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="types" select="$json?diagramTypes?*"/>
      <xsl:if test="empty($types)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: "diagramTypes" is empty: add at least one diagram type.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="keys" select="for $t in $types return if ($t instance of map(*)) then f:typeKey($t?name) else ''"/>
      <xsl:for-each select="$types">
         <xsl:variable name="n" select="position()"/>
         <xsl:variable name="where" select="$label || ': diagram type ' || $n"/>
         <xsl:if test="not(. instance of map(*))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be an object: { "name": ..., "description": ..., "connectedDiagrams": [...] }.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:for-each select="map:keys(.)[not(. = ('name', 'description', 'connectedDiagrams'))]">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> has an unknown field "<xsl:value-of select="."/>": use "name", "description" and "connectedDiagrams".</xsl:with-param></xsl:call-template>
         </xsl:for-each>
         <xsl:if test="not(.?name instance of xs:string) or normalize-space(.?name) = ''">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs a "name" (text).</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="count($keys[. = f:typeKey(current()?name)]) gt 1">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: another diagram type is also named "<xsl:value-of select="normalize-space(.?name)"/>" (upper and lower case count as the same).</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="exists(.?description) and not(.?description instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "description" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="exists(.?connectedDiagrams) and not(.?connectedDiagrams instance of array(*))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "connectedDiagrams" must be an array of diagram type names.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:for-each select="$types">
         <xsl:variable name="where" select="$label || ': &quot;' || normalize-space(.?name) || '&quot; connectedDiagrams'"/>
         <xsl:variable name="connected" select="for $c in .?connectedDiagrams?* return f:typeName($c, $where, $types)"/>
         <xsl:if test="f:typeKey(.?name) = (for $c in $connected return f:typeKey($c))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> lists the diagram type itself.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="count($connected) ne count(distinct-values($connected))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> lists a diagram type twice.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:sequence select="map { 'name': normalize-space(.?name), 'description': normalize-space(string((.?description, '')[1])), 'connected': $connected }"/>
      </xsl:for-each>
   </xsl:function>

   <!-- One diagram type name, as written in diagram-types.json -->
   <xsl:function name="f:typeName" as="xs:string">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="types" as="item()*"/>
      <xsl:if test="not($value instance of xs:string) or normalize-space($value) = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: a diagram type name must be text.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="found" select="$types[f:typeKey(?name) = f:typeKey($value)]"/>
      <xsl:if test="empty($found)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "<xsl:value-of select="normalize-space($value)"/>" is not a diagram type of diagram-types.json. The diagram types are: <xsl:value-of select="for $t in $types return '&quot;' || normalize-space($t?name) || '&quot;'" separator=", "/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:sequence select="normalize-space($found[1]?name)"/>
   </xsl:function>

   <!-- A rule's "diagramType": a non-empty array of diagram type names -->
   <xsl:function name="f:diagramTypeNames" as="xs:string+">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="types" as="map(*)*"/>
      <xsl:if test="not($value instance of array(*)) or array:size($value) = 0">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs "diagramType": the list of diagram types it belongs to, e.g. ["<xsl:value-of select="$types[1]?name"/>"].</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="names" select="for $v in $value?* return f:typeName($v, $where || ' diagramType', $types)"/>
      <xsl:if test="count($names) ne count(distinct-values($names))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "diagramType" lists a diagram type twice.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:sequence select="$names"/>
   </xsl:function>
</xsl:stylesheet>
